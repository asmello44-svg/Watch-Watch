package com.watchwatcher.app.data.news

import com.watchwatcher.app.Features
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.db.NewsCategory

data class NewsFeed(
    val id: String,
    val name: String,
    val url: String,
    val description: String,
    val custom: Boolean = false,
)

/** Watch publications and searches that feed the News tab. */
object NewsFeeds {

    private const val GOOGLE_NEWS = "https://news.google.com/rss/search"

    private fun googleNews(query: String) = "$GOOGLE_NEWS?q=${Urls.encode(query)}&hl=en-US&gl=US&ceid=US:en"

    /** Whether [url] is a Google News search feed, which the Play version leaves out (see [Features.googleNewsFeeds]). */
    fun isGoogleNews(url: String) = url.startsWith(GOOGLE_NEWS)

    /** The feeds this version of the app reads unless the user turns them off. */
    val defaults: List<NewsFeed>
        get() = if (Features.googleNewsFeeds) all else all.filterNot { isGoogleNews(it.url) }

    private val all: List<NewsFeed> = listOf(
        NewsFeed("fratello", "Fratello", "https://www.fratellowatches.com/feed/", "Reviews, launches and collector stories"),
        NewsFeed("monochrome", "Monochrome", "https://monochrome-watches.com/feed/", "In-depth reviews and novelties"),
        // aBlogtoWatch and WatchTime refuse apps that read their feeds directly, so their stories come via Google News.
        NewsFeed("ablogtowatch", "aBlogtoWatch", googleNews("site:ablogtowatch.com when:14d"), "Hands-on reviews and industry news, via Google News"),
        NewsFeed("wornandwound", "Worn & Wound", "https://wornandwound.com/feed/", "Independent and value-focused watches"),
        NewsFeed("timeandtide", "Time+Tide", "https://timeandtidewatches.com/feed/", "News, launches and video"),
        NewsFeed("watchtime", "WatchTime", googleNews("site:watchtime.com when:14d"), "Launches, tests and industry reporting, via Google News"),
        NewsFeed("teddybaldassarre", "Teddy Baldassarre", "https://teddybaldassarre.com/blogs/watches.atom", "Buying guides, reviews and new releases"),
        NewsFeed(
            "launches", "New releases",
            googleNews("(watch OR watches) (unveils OR launches OR introduces OR \"new release\") (Rolex OR Omega OR Tudor OR \"Patek Philippe\" OR \"Audemars Piguet\" OR Seiko OR \"Grand Seiko\" OR Cartier OR IWC OR Breitling) when:7d"),
            "Launch announcements across the web",
        ),
        NewsFeed(
            "industry", "Industry & auctions",
            googleNews("(\"watch industry\" OR \"Swiss watch exports\" OR \"Watches and Wonders\" OR \"watch auction\" OR \"Phillips watches\") when:14d"),
            "Business, exports, fairs and auction results",
        ),
    )

    fun customFeedId(url: String) = "custom:" + url.hashCode().toUInt().toString(16)

    fun custom(url: String) = NewsFeed(
        id = customFeedId(url),
        name = Urls.host(url) ?: url,
        url = url,
        description = url,
        custom = true,
    )

    /** Google News search feed for a specific watch, used for reviews and the watch's own news. */
    fun searchFeed(query: String) = googleNews(query)
}

/** Assigns a category to an article from its headline and summary. */
object NewsClassifier {
    private val auction = listOf("auction", "phillips", "christie", "sotheby", "bonhams", "hammer price", "sold for", "lot ")
    private val event = listOf("watches and wonders", "watches & wonders", "geneva watch days", "gphg", "dubai watch week", "windup", "baselworld", "watch fair", "time to watches")
    private val review = listOf("review", "hands-on", "hands on", "week on the wrist", "tested", "in-depth", "in depth", "long-term", "we wore", "on the wrist")
    private val launch = listOf("introduc", "unveil", "launch", "debut", "new release", "novelt", "announc", "reveals", "presents", "limited edition", "first look", "releases", "drops")
    private val industry = listOf("ceo", "exports", "tariff", "acqui", "revenue", "sales", "swatch group", "richemont", "lvmh", "retail", "price increase", "prices rise", "market", "report", "boutique", "profit")

    fun classify(title: String, summary: String?): NewsCategory {
        val t = title.lowercase()
        val s = (summary ?: "").lowercase()
        fun has(words: List<String>, text: String) = words.any { text.contains(it) }
        return when {
            has(auction, t) -> NewsCategory.AUCTION
            has(event, t) -> NewsCategory.EVENT
            has(review, t) -> NewsCategory.REVIEW
            has(launch, t) -> NewsCategory.LAUNCH
            has(industry, t) -> NewsCategory.INDUSTRY
            has(review, s) -> NewsCategory.REVIEW
            has(launch, s) -> NewsCategory.LAUNCH
            has(auction, s) -> NewsCategory.AUCTION
            else -> NewsCategory.OTHER
        }
    }
}
