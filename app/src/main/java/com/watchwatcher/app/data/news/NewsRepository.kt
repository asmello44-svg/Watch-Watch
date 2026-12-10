package com.watchwatcher.app.data.news

import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.NewsDao
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.settings.AppSettings
import com.watchwatcher.app.data.settings.SettingsRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest

data class NewsSyncResult(val newArticles: List<NewsArticleEntity>, val failedFeeds: List<String>)

class NewsRepository(
    private val http: Http,
    private val dao: NewsDao,
    private val settings: SettingsRepository,
) {
    val articles: Flow<List<NewsArticleEntity>> = dao.observeLatest()

    fun feeds(s: AppSettings): List<Pair<NewsFeed, Boolean>> =
        (NewsFeeds.defaults + s.customFeeds.map(NewsFeeds::custom)).map { it to (it.id !in s.disabledFeedIds) }

    suspend fun markRead(id: String) = dao.markRead(id)
    suspend fun setBookmarked(id: String, bookmarked: Boolean) = dao.setBookmarked(id, bookmarked)
    suspend fun markNotified(ids: List<String>) = dao.markNotified(ids)

    /** Fetches every enabled feed and stores articles we haven't seen before. */
    suspend fun sync(): NewsSyncResult = coroutineScope {
        val s = settings.current()
        val enabled = feeds(s).filter { it.second }.map { it.first }
        val known = dao.allIds().toHashSet()
        val failed: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
        val fetched = enabled.map { feed ->
            async {
                runCatching { fetchFeed(feed) }
                    .onFailure { failed += feed.name }
                    .getOrDefault(emptyList())
            }
        }.flatMap { it.await() }

        val fresh = fetched
            .distinctBy { it.id }
            .distinctBy { it.title.lowercase().take(80) }
            .filter { it.id !in known }
        if (fresh.isNotEmpty()) dao.insertAll(fresh)
        dao.pruneOlderThan(System.currentTimeMillis() - RETENTION_MS)
        NewsSyncResult(fresh, failed.toList())
    }

    suspend fun fetchFeed(feed: NewsFeed): List<NewsArticleEntity> {
        val xml = http.get(feed.url)
        val parsed = FeedParser.parse(xml, feed.url)
        val now = System.currentTimeMillis()
        return parsed.items.map { item ->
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

        fun idFor(url: String): String =
            MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)

        /**
         * Picks the articles worth a push notification: launches/news that mention a brand or model the
         * user owns or wants, plus anything matching their custom keywords.
         */
        fun selectForNotification(
            articles: List<NewsArticleEntity>,
            interests: Set<String>,
            keywords: Set<String>,
            onlyMyBrands: Boolean,
        ): List<NewsArticleEntity> {
            val terms = (interests + keywords).map { it.lowercase().trim() }.filter { it.length >= 3 }
            return articles.filter { a ->
                val text = (a.title + " " + (a.summary ?: "")).lowercase()
                val mentionsInterest = terms.any { text.contains(it) }
                mentionsInterest || (!onlyMyBrands && a.category == com.watchwatcher.app.data.db.NewsCategory.LAUNCH)
            }
        }
    }
}
