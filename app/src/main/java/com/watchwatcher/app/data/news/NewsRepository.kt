package com.watchwatcher.app.data.news

import com.watchwatcher.app.data.ExcludedSources
import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.NewsDao
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.settings.AppSettings
import com.watchwatcher.app.data.settings.SettingsRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest

data class NewsSyncResult(
    val newArticles: List<NewsArticleEntity>,
    val failedFeeds: List<String>,
    /** Nothing was stored before this sync: the initial import, which shouldn't flood the notification shade. */
    val firstSync: Boolean = false,
)

class NewsRepository(
    private val http: Http,
    private val dao: NewsDao,
    private val settings: SettingsRepository,
) {
    val articles: Flow<List<NewsArticleEntity>> = dao.observeLatest()
    val bookmarked: Flow<List<NewsArticleEntity>> = dao.observeBookmarked()

    fun feeds(s: AppSettings): List<Pair<NewsFeed, Boolean>> =
        (NewsFeeds.defaults + s.customFeeds.map(NewsFeeds::custom)).map { it to (it.id !in s.disabledFeedIds) }

    suspend fun markRead(id: String) = dao.markRead(id)
    suspend fun setBookmarked(id: String, bookmarked: Boolean) = dao.setBookmarked(id, bookmarked)
    suspend fun markNotified(ids: List<String>) = dao.markNotified(ids)

    /** Deletes stories from sources the app no longer shows (see [ExcludedSources]), saved ones included. */
    suspend fun removeExcluded() = ExcludedSources.likePatterns.forEach { dao.deleteFromSource(it) }

    /** Fetches every enabled feed and stores articles we haven't seen before. */
    suspend fun sync(): NewsSyncResult = coroutineScope {
        val s = settings.current()
        val enabled = feeds(s).filter { it.second }.map { it.first }
        removeExcluded()
        val known = dao.allIds().toHashSet()
        val failed: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
        val fetched = enabled.map { feed ->
            async {
                runCatching { fetchFeed(feed) }
                    .onFailure { failed += feed.name }
                    .getOrDefault(emptyList())
            }
        }.flatMap { it.await() }

        val now = System.currentTimeMillis()
        val fresh = newArticles(fetched, known, now)
        if (fresh.isNotEmpty()) dao.insertAll(fresh)
        dao.pruneOlderThan(now - RETENTION_MS)
        NewsSyncResult(fresh, failed.toList(), firstSync = known.isEmpty())
    }

    suspend fun fetchFeed(feed: NewsFeed): List<NewsArticleEntity> {
        val xml = http.get(feed.url)
        val parsed = FeedParser.parse(xml, feed.url)
        val now = System.currentTimeMillis()
        return parsed.items.filterNot { ExcludedSources.matches(it.sourceName, it.sourceUrl, it.link) }.map { item ->
            NewsArticleEntity(
                id = idFor(item.link),
                title = item.title,
                url = item.link,
                sourceName = item.sourceName ?: feed.name.takeUnless { feed.custom } ?: parsed.title ?: feed.name,
                feedId = feed.id,
                summary = item.summary,
                imageUrl = item.imageUrl,
                publishedAt = item.publishedAt?.coerceAtMost(now) ?: now,
                category = NewsClassifier.classify(item.title, item.summary),
            )
        }
    }

    /** Validates a feed URL before the user adds it. */
    suspend fun testFeed(url: String): Result<Int> = runCatching {
        FeedParser.parse(http.get(url), url).items.size.also { require(it > 0) { "No articles found at that address" } }
    }

    companion object {
        private const val RETENTION_MS = 60L * 24 * 60 * 60 * 1000
        private const val NOTIFY_WINDOW_MS = 3L * 24 * 60 * 60 * 1000

        /**
         * Fetched articles not stored yet. Stories older than the retention window are skipped: they would be
         * pruned straight away and then come back as "new" on every sync.
         */
        fun newArticles(fetched: List<NewsArticleEntity>, known: Set<String>, now: Long): List<NewsArticleEntity> =
            fetched
                .filter { it.publishedAt >= now - RETENTION_MS }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase().take(80) }
                .filter { it.id !in known }

        fun idFor(url: String): String =
            MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)

        /**
         * Picks the articles worth a push notification: recent launches/news that mention a brand or model
         * the user owns or wants, plus anything matching their custom keywords. Stories more than a few days
         * old (such as a newly added feed's back catalogue) aren't news any more.
         */
        fun selectForNotification(
            articles: List<NewsArticleEntity>,
            interests: Set<String>,
            keywords: Set<String>,
            onlyMyBrands: Boolean,
            now: Long = System.currentTimeMillis(),
        ): List<NewsArticleEntity> {
            val terms = (interests + keywords).map { it.lowercase().trim() }.filter { it.length >= 3 }
            return articles.filter { a -> a.publishedAt >= now - NOTIFY_WINDOW_MS }.filter { a ->
                val text = (a.title + " " + (a.summary ?: "")).lowercase()
                val mentionsInterest = terms.any { text.contains(it) }
                mentionsInterest || (!onlyMyBrands && a.category == com.watchwatcher.app.data.db.NewsCategory.LAUNCH)
            }
        }
    }
}
