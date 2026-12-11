package com.watchwatcher.app.data.reviews

import com.watchwatcher.app.Features
import com.watchwatcher.app.data.ExcludedSources
import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.news.FeedParser
import com.watchwatcher.app.data.news.NewsFeeds
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import org.jsoup.Jsoup

data class Publication(val name: String, val domain: String, val wordpress: Boolean)

data class Review(
    val title: String,
    val url: String,
    val publication: String,
    val publishedAt: Long?,
    val excerpt: String?,
    val imageUrl: String?,
)

/** Reviews of a watch from established watch publications. */
class ReviewRepository(private val http: Http) {

    suspend fun reviewsFor(brand: String, model: String, reference: String): List<Review> = coroutineScope {
        val subject = "$brand $model".trim()
        // Google News search feeds are for personal use, so the Play version reads the publications directly.
        val fromNews = async { if (Features.googleNewsFeeds) runCatching { googleNews(subject) }.getOrDefault(emptyList()) else emptyList() }
        val fromWordPress = PUBLICATIONS.filter { it.wordpress }.map { pub ->
            async { runCatching { wordpressSearch(pub, subject) }.getOrDefault(emptyList()) }
        }
        val all = fromNews.await() + fromWordPress.flatMap { it.await() }
        val keyTerms = SearchNormalizer.tokens(model).filter { it.length >= 3 }.take(3)
        all
            .filter { r ->
                val t = r.title.lowercase()
                keyTerms.isEmpty() || keyTerms.any { t.contains(it) } || t.contains(reference.lowercase().takeIf { it.length >= 4 } ?: "\u0000")
            }
            .distinctBy { it.url.substringBefore('?').trimEnd('/') }
            .distinctBy { it.title.lowercase().take(70) }
            .sortedByDescending { it.publishedAt ?: 0 }
            .take(30)
    }

    private suspend fun googleNews(subject: String): List<Review> {
        val sites = PUBLICATIONS.joinToString(" OR ") { "site:${it.domain.removePrefix("www.")}" }
        val url = NewsFeeds.searchFeed("\"$subject\" ($sites)")
        return FeedParser.parse(http.get(url), url).items.mapNotNull { item ->
            // Google News also lists the publications' online shops (shop.<publication>.com): product pages, not reviews.
            if (isShop(item.sourceUrl, item.sourceName)) return@mapNotNull null
            if (ExcludedSources.matches(item.sourceName, item.sourceUrl, item.link)) return@mapNotNull null
            Review(
                title = item.title,
                url = item.link,
                // Use one name per publication ("Fratello", not "Fratello Watches" from Google News).
                publication = publicationFor(item.sourceUrl) ?: item.sourceName ?: "Watch press",
                publishedAt = item.publishedAt,
                excerpt = item.summary,
                imageUrl = item.imageUrl,
            )
        }
    }

    private suspend fun wordpressSearch(pub: Publication, subject: String): List<Review> {
        val url = "https://${pub.domain}/wp-json/wp/v2/posts?search=${Urls.encode(subject)}&per_page=5&_fields=title,link,date_gmt,excerpt,yoast_head_json"
        val posts = Http.json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(WpPost.serializer()), http.get(url))
        return posts.mapNotNull { p ->
            val title = p.title?.rendered?.let { Jsoup.parse(it).text() } ?: return@mapNotNull null
            Review(
                title = title,
                url = p.link ?: return@mapNotNull null,
                publication = pub.name,
                publishedAt = p.date_gmt?.let { FeedParser.parseDate(it + "Z") },
                excerpt = p.excerpt?.rendered?.let { Jsoup.parse(it).text().take(280) },
                imageUrl = p.yoast_head_json?.og_image?.firstOrNull()?.url,
            )
        }
    }

    private fun isShop(sourceUrl: String?, sourceName: String?): Boolean {
        val host = sourceUrl?.let { Urls.host(it) }.orEmpty()
        return SHOP_HOST.containsMatchIn(host) || SHOP_NAME.containsMatchIn(sourceName.orEmpty())
    }

    private fun publicationFor(url: String?): String? {
        val host = url?.let { Urls.host(it) } ?: return null
        return PUBLICATIONS.firstOrNull { Urls.isOnSite(host, it.domain) }?.name
    }

    @Serializable private data class Rendered(val rendered: String? = null)
    @Serializable private data class OgImage(val url: String? = null)
    @Serializable private data class YoastHead(val og_image: List<OgImage>? = null)
    @Serializable private data class WpPost(
        val title: Rendered? = null,
        val link: String? = null,
        val date_gmt: String? = null,
        val excerpt: Rendered? = null,
        val yoast_head_json: YoastHead? = null,
    )

    companion object {
        private val SHOP_HOST = Regex("^(shop|store)\\.", RegexOption.IGNORE_CASE)
        private val SHOP_NAME = Regex("\\b(shop|store)$", RegexOption.IGNORE_CASE)

        val PUBLICATIONS = listOf(
            Publication("Fratello", "www.fratellowatches.com", wordpress = true),
            Publication("Monochrome", "monochrome-watches.com", wordpress = true),
            Publication("aBlogtoWatch", "www.ablogtowatch.com", wordpress = true),
            Publication("Worn & Wound", "wornandwound.com", wordpress = true),
            Publication("Time+Tide", "timeandtidewatches.com", wordpress = true),
            Publication("WatchTime", "www.watchtime.com", wordpress = true),
            Publication("Revolution", "www.revolutionwatch.com", wordpress = false),
            Publication("Robb Report", "robbreport.com", wordpress = false),
            Publication("GQ", "www.gq.com", wordpress = false),
            Publication("WatchPro", "www.watchpro.com", wordpress = false),
            Publication("Europa Star", "www.europastar.com", wordpress = false),
            Publication("Teddy Baldassarre", "teddybaldassarre.com", wordpress = false),
        )
    }
}
