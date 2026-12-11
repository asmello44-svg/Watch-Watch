package com.watchwatcher.app.data.video

import com.watchwatcher.app.data.ExcludedSources
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.news.FeedParser
import kotlinx.serialization.Serializable
import org.jsoup.parser.Parser

data class Video(
    val id: String,
    val title: String,
    val channel: String,
    val publishedAt: Long?,
    val thumbnailUrl: String?,
    val trustedChannel: Boolean,
) {
    val watchUrl: String get() = "https://www.youtube.com/watch?v=$id"
}

data class ChannelSearch(val channel: String, val url: String)

/**
 * YouTube reviews. With a YouTube Data API key the app lists videos in-app; without one it
 * offers search links that open in the YouTube app.
 */
class VideoRepository(private val http: Http) {

    suspend fun search(brand: String, model: String, reference: String, apiKey: String): List<Video> {
        val q = "$brand $model ${reference.takeIf { it.length in 4..20 } ?: ""} review".replace(Regex("\\s+"), " ").trim()
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=20" +
            "&relevanceLanguage=en&safeSearch=moderate&q=${Urls.encode(q)}&key=${Urls.encode(apiKey)}"
        val response = Http.json.decodeFromString(SearchResponse.serializer(), http.get(url))
        return response.items.orEmpty().mapNotNull { item ->
            val id = item.id?.videoId ?: return@mapNotNull null
            val s = item.snippet ?: return@mapNotNull null
            val channel = Parser.unescapeEntities(s.channelTitle ?: "", false)
            if (ExcludedSources.matches(channel)) return@mapNotNull null
            Video(
                id = id,
                title = Parser.unescapeEntities(s.title ?: "", false),
                channel = channel,
                publishedAt = FeedParser.parseDate(s.publishedAt),
                thumbnailUrl = s.thumbnails?.high?.url ?: s.thumbnails?.medium?.url,
                trustedChannel = TRUSTED_CHANNELS.any { channel.contains(it, ignoreCase = true) },
            )
        }.sortedByDescending { it.trustedChannel }
    }

    @Serializable private data class SearchResponse(val items: List<Item>? = null)
    @Serializable private data class Item(val id: ItemId? = null, val snippet: Snippet? = null)
    @Serializable private data class ItemId(val videoId: String? = null)
    @Serializable private data class Snippet(
        val title: String? = null,
        val channelTitle: String? = null,
        val publishedAt: String? = null,
        val thumbnails: Thumbnails? = null,
    )
    @Serializable private data class Thumbnails(val medium: Thumb? = null, val high: Thumb? = null)
    @Serializable private data class Thumb(val url: String? = null)

    companion object {
        /** Well-known watch review channels; their videos are ranked first and labelled. */
        val TRUSTED_CHANNELS = listOf(
            "Teddy Baldassarre",
            "Watchfinder",
            "The Urban Gentry",
            "Federico Talks Watches",
            "Fratello",
            "Monochrome",
            "aBlogtoWatch",
            "Time+Tide",
            "Time and Tide",
            "Worn & Wound",
            "Bark and Jack",
            "Long Island Watch",
            "Nico Leonard",
            "WatchBox",
            "The 1916 Company",
            "Bob's Watches",
            "Crown & Caliber",
        )

        fun searchUrl(query: String) = "https://www.youtube.com/results?search_query=${Urls.encode(query)}"

        fun reviewSearchUrl(brand: String, model: String) = searchUrl("$brand $model review")

        fun channelSearches(brand: String, model: String): List<ChannelSearch> =
            listOf("Teddy Baldassarre", "Watchfinder & Co.", "The Urban Gentry", "Federico Talks Watches", "Fratello")
                .map { ChannelSearch(it, searchUrl("$it $brand $model")) }
    }
}
