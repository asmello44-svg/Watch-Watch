package com.watchwatcher.app.data.video

import com.watchwatcher.app.data.ExcludedSources
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.news.FeedParser
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/** A watch channel on YouTube. */
data class Creator(val name: String, val channelId: String) {
    val feedUrl: String get() = "https://www.youtube.com/feeds/videos.xml?channel_id=$channelId"
    val pageUrl: String get() = "https://www.youtube.com/channel/$channelId"
}

object Creators {
    val ALL = listOf(
        Creator("Teddy Baldassarre", "UCLGp7H4XuzA9TLJ0L4PUx8w"),
        Creator("Nico Leonard", "UCXPXfAAo-yV6Y-0PZecwBLw"),
        Creator("Watchfinder & Co.", "UCLaoR2K7Dsa_KUK-DVpdZZA"),
        Creator("Bark and Jack", "UCvIIb5YF8sUnm1D62jCvVVw"),
        Creator("Andrew Morgan Watches", "UCOu5VKZIHDXS-cHn9TOC0Qg"),
        Creator("Wristwatch Revival", "UCD80T1s2Za4K682CQDGwEKQ"),
        Creator("Jenni Elle", "UC4TLvsSDZQb-TBrhDID3jPg"),
        Creator("The Urban Gentry", "UC0ulDfOIUVoZAhHPuCTiawg"),
        Creator("Federico Talks Watches", "UCH27JDu8g6tPDIjDikVGPog"),
        Creator("Long Island Watch", "UCSEvXHaDCfaWRi0Nulu7Efw"),
        Creator("Just One More Watch", "UCzllztCuniR_83Fwuz70xcg"),
        Creator("Time+Tide", "UCiFuEiM9ykfiJpzd6mW6ZlA"),
        Creator("Fratello", "UCw95ddMBmNGGOFA5m1j96GA"),
        Creator("Monochrome Watches", "UChVwHVVizBsProHXO3rSisg"),
        Creator("aBlogtoWatch", "UCfaFafye0-ftr3roPVRU-Fg"),
        Creator("Worn & Wound", "UCYmdliVZaaxsqE6jiCzVnhA"),
        Creator("The 1916 Company", "UCpn6IctAyZPk1QoHUAAJUnQ"),
        Creator("Bob's Watches", "UClaDscm5Bz-bQEQavSvhttA"),
        Creator("Random Rob", "UCgJzRfE1tXOheX3EPjVXmIw"),
    )
}

enum class VideoTopic(val label: String) {
    REVIEW("Reviews"),
    LEARN("Learn"),
    STORY("Stories");

    companion object {
        private val review = Regex("review|hands[- ]on|\\bvs\\.?\\b|versus|unbox|worth (it|the|buying)|on the wrist|first (look|impressions)|\\bbest\\b|\\btop \\d|better than|should you buy|(buy|get|own) (this|one)|compar|value for|under \\$|new release", RegexOption.IGNORE_CASE)
        private val learn = Regex("\\bhow\\b|\\bwhy\\b|\\bwhat\\b|explain|guide|history|\\btips?\\b|mistake|beginner|need to know|should know|\\b101\\b|learn|truth|\\bfacts?\\b|difference|restor|repair|service|movement|things", RegexOption.IGNORE_CASE)

        /** Sorted from the title alone, which is all a channel's feed says about a video. */
        fun of(title: String): VideoTopic = when {
            review.containsMatchIn(title) -> REVIEW
            learn.containsMatchIn(title) -> LEARN
            else -> STORY
        }
    }
}

@Serializable
data class CreatorVideo(
    val id: String,
    val title: String,
    val creator: String,
    val publishedAt: Long = 0,
    val views: Long = 0,
) {
    val watchUrl: String get() = "https://www.youtube.com/watch?v=$id"
    val thumbnailUrl: String get() = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    val topic: VideoTopic get() = VideoTopic.of(title)
}

@Serializable
data class VideoShelf(val fetchedAt: Long = 0, val videos: List<CreatorVideo> = emptyList())

/**
 * New videos from well-known watch channels, from each channel's public feed: no key or account needed.
 * With a YouTube key, also each channel's most watched videos of all time.
 */
class VideoFeeds(
    private val http: Http,
    private val dir: File,
    private val creators: List<Creator> = Creators.ALL,
    private val now: () -> Long = System::currentTimeMillis,
    private val api: String = "https://www.googleapis.com/youtube/v3",
    private val feedUrl: (Creator) -> String = Creator::feedUrl,
) {
    private val lock = Mutex()

    /** What was loaded last, straight from the phone. */
    suspend fun saved(): VideoShelf = read(LATEST)

    suspend fun latest(force: Boolean = false): VideoShelf = lock.withLock {
        val saved = read(LATEST)
        if (!force && saved.isFresh(FRESH_MS)) return saved
        val videos = fromEach(saved) { c -> parse(http.get(feedUrl(c)), c.name) }
        VideoShelf(now(), videos.sortedByDescending { it.publishedAt }).also { write(LATEST, it) }
    }

    private fun VideoShelf.isFresh(forMs: Long) = videos.isNotEmpty() && now() - fetchedAt in 0 until forMs

    /** Asks every channel, a few at once. One that doesn't answer keeps the videos it had; if none do, this throws. */
    private suspend fun fromEach(saved: VideoShelf, ask: suspend (Creator) -> List<CreatorVideo>): List<CreatorVideo> {
        val gate = Semaphore(4)
        val results = coroutineScope { creators.map { c -> async { gate.withPermit { c to runCatching { ask(c) } } } }.awaitAll() }
        if (results.none { it.second.isSuccess }) results.firstOrNull()?.second?.getOrThrow()
        val missing = results.filter { it.second.isFailure }.map { it.first.name }.toSet()
        return (results.flatMap { it.second.getOrDefault(emptyList()) } + saved.videos.filter { it.creator in missing }).distinctBy { it.id }
    }

    /**
     * Each channel's most watched videos ever. Needs the user's YouTube key; loaded once a week, and at most
     * once a day when asked again: each time uses a fifth of what YouTube allows a key per day.
     */
    suspend fun allTime(key: String, force: Boolean = false): VideoShelf = lock.withLock {
        val saved = read(ALL_TIME)
        if (saved.isFresh(if (force) DAY_MS else WEEK_MS)) return saved
        val found = fromEach(saved) { c ->
            Http.json.decodeFromString(
                Search.serializer(),
                http.get("$api/search?part=snippet&type=video&order=viewCount&maxResults=6&channelId=${c.channelId}&key=${Urls.encode(key)}"),
            ).items.mapNotNull { it.id.videoId?.let { id -> CreatorVideo(id, Parser.unescapeEntities(it.snippet.title, false), c.name, FeedParser.parseDate(it.snippet.publishedAt) ?: 0) } }
                .filterNot { isLeftOut(it.title) }
        }
        val views = found.map { it.id }.chunked(50).flatMap { ids ->
            Http.json.decodeFromString(Stats.serializer(), http.get("$api/videos?part=statistics&id=${ids.joinToString(",")}&key=${Urls.encode(key)}")).items
        }.associate { it.id to (it.statistics.viewCount?.toLongOrNull() ?: 0) }
        VideoShelf(now(), found.map { it.copy(views = views[it.id] ?: it.views) }.sortedByDescending { it.views }).also { write(ALL_TIME, it) }
    }

    private suspend fun read(name: String): VideoShelf = withContext(Dispatchers.IO) {
        runCatching { Http.json.decodeFromString(VideoShelf.serializer(), File(dir, name).readText()) }.getOrDefault(VideoShelf())
    }

    private suspend fun write(name: String, shelf: VideoShelf) = withContext(Dispatchers.IO) {
        runCatching { dir.mkdirs(); File(dir, name).writeText(Http.json.encodeToString(VideoShelf.serializer(), shelf)) }
        Unit
    }

    @Serializable private data class Search(val items: List<Found> = emptyList())
    @Serializable private data class Found(val id: FoundId = FoundId(), val snippet: Snippet = Snippet())
    @Serializable private data class FoundId(val videoId: String? = null)
    @Serializable private data class Snippet(val title: String = "", val publishedAt: String? = null)
    @Serializable private data class Stats(val items: List<Counted> = emptyList())
    @Serializable private data class Counted(val id: String = "", val statistics: Counts = Counts())
    @Serializable private data class Counts(val viewCount: String? = null)

    companion object {
        private const val LATEST = "latest.json"
        private const val ALL_TIME = "all-time.json"
        private const val FRESH_MS = 2 * 60 * 60 * 1000L
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val WEEK_MS = 7 * DAY_MS
        private val videoId = Regex("[A-Za-z0-9_-]{11}")

        private fun isLeftOut(title: String) = title.contains("#shorts", ignoreCase = true) || ExcludedSources.matches(title)

        /** Reads a channel's feed. Shorts are left out: this is a place to sit down and watch. */
        fun parse(xml: String, creator: String): List<CreatorVideo> =
            Jsoup.parse(xml, "", Parser.xmlParser()).getElementsByTag("entry").mapNotNull { e ->
                fun text(tag: String) = e.getElementsByTag(tag).firstOrNull()?.text()?.trim().orEmpty()
                val id = text("yt:videoId").takeIf(videoId::matches) ?: return@mapNotNull null
                val title = text("title").ifEmpty { return@mapNotNull null }
                if (e.getElementsByTag("link").any { "/shorts/" in it.attr("href") } || isLeftOut(title)) return@mapNotNull null
                CreatorVideo(
                    id, title, creator,
                    FeedParser.parseDate(text("published")) ?: 0,
                    e.getElementsByTag("media:statistics").firstOrNull()?.attr("views")?.toLongOrNull() ?: 0,
                )
            }
    }
}
