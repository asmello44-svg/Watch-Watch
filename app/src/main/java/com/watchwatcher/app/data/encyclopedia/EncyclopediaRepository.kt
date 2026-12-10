package com.watchwatcher.app.data.encyclopedia

import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.net.HttpException
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.specs.Manufacturers
import kotlinx.serialization.Serializable

data class EncyclopediaSummary(
    val title: String,
    val description: String?,
    val extract: String,
    val thumbnailUrl: String?,
    val pageUrl: String,
    val sourceName: String = "Wikipedia",
)

data class EncyclopediaHit(val title: String, val description: String?, val thumbnailUrl: String?)

data class DatabaseLink(val name: String, val description: String, val url: String)

/** Model and brand background from Wikipedia, plus links into the main watch reference databases. */
class EncyclopediaRepository(private val http: Http) {

    private val cache: MutableMap<String, EncyclopediaSummary?> = java.util.Collections.synchronizedMap(HashMap())

    suspend fun summary(title: String): EncyclopediaSummary? {
        cache[title]?.let { return it }
        val url = "https://en.wikipedia.org/api/rest_v1/page/summary/${Urls.encode(title.replace(' ', '_'))}?redirect=true"
        val result = try {
            val s = Http.json.decodeFromString(Summary.serializer(), http.get(url, asBrowser = false))
            if (s.type == "disambiguation" || s.extract.isNullOrBlank()) null
            else EncyclopediaSummary(
                title = s.title ?: title,
                description = s.description,
                extract = s.extract,
                thumbnailUrl = s.thumbnail?.source,
                pageUrl = s.content_urls?.desktop?.page ?: "https://en.wikipedia.org/wiki/${Urls.encode(title.replace(' ', '_'))}",
            )
        } catch (e: HttpException) {
            if (e.code == 404) null else throw e
        }
        cache[title] = result
        return result
    }

    suspend fun search(query: String, limit: Int = 8): List<EncyclopediaHit> {
        val url = "https://en.wikipedia.org/w/rest.php/v1/search/title?q=${Urls.encode(query)}&limit=$limit"
        val response = Http.json.decodeFromString(SearchResponse.serializer(), http.get(url, asBrowser = false))
        return response.pages.orEmpty().mapNotNull { p ->
            val title = p.title ?: return@mapNotNull null
            EncyclopediaHit(title, p.description, p.thumbnail?.url?.let { if (it.startsWith("//")) "https:$it" else it })
        }
    }

    /** Best available article about the model line (e.g. "Omega Speedmaster"), then the brand. */
    suspend fun overviewFor(brand: String, family: String?, model: String): List<EncyclopediaSummary> {
        val modelTitle = family?.takeIf { it.isNotBlank() }?.let { "$brand $it" }
            ?: "$brand ${model.split(' ').firstOrNull().orEmpty()}"
        val modelSummary = runCatching { summary(modelTitle)?.takeIf(::isAboutWatches) }.getOrNull()
            ?: runCatching {
                search("$modelTitle watch", 5)
                    .filter { it.title.contains(brand, ignoreCase = true) && !it.title.equals(brand, ignoreCase = true) }
                    .firstNotNullOfOrNull { hit -> summary(hit.title)?.takeIf(::isAboutWatches) }
            }.getOrNull()
        // Many brand names mean something else on Wikipedia ("Omega" is the Greek letter, "Tudor" a
        // disambiguation page), so use the brand's known article, and accept any other only if it is about watches.
        val brandSummary = runCatching {
            Manufacturers.forBrand(brand)?.wikipedia?.let { summary(it) }
                ?: summary(brand)?.takeIf(::isAboutWatches)
                ?: summary("$brand (watchmaker)")?.takeIf(::isAboutWatches)
                ?: search("$brand watch", 5)
                    .filter { it.title.startsWith(brand, ignoreCase = true) && WATCH_WORDS.containsMatchIn(it.description.orEmpty()) }
                    .firstNotNullOfOrNull { hit -> summary(hit.title)?.takeIf(::isAboutWatches) }
        }.getOrNull()
        return listOfNotNull(modelSummary, brandSummary).distinctBy { it.title }
    }

    private fun isAboutWatches(s: EncyclopediaSummary) =
        WATCH_WORDS.containsMatchIn(s.description.orEmpty()) || WATCH_WORDS.containsMatchIn(s.extract.take(400))

    @Serializable private data class Thumbnail(val source: String? = null)
    @Serializable private data class Desktop(val page: String? = null)
    @Serializable private data class ContentUrls(val desktop: Desktop? = null)
    @Serializable private data class Summary(
        val type: String? = null,
        val title: String? = null,
        val description: String? = null,
        val extract: String? = null,
        val thumbnail: Thumbnail? = null,
        val content_urls: ContentUrls? = null,
    )
    @Serializable private data class SearchThumb(val url: String? = null)
    @Serializable private data class SearchPage(val title: String? = null, val description: String? = null, val thumbnail: SearchThumb? = null)
    @Serializable private data class SearchResponse(val pages: List<SearchPage>? = null)

    companion object {
        private val WATCH_WORDS = Regex("watch|horolog|timepiece|chronograph|chronometer", RegexOption.IGNORE_CASE)

        fun databaseLinks(brand: String, model: String, reference: String): List<DatabaseLink> {
            val ref = reference.ifBlank { model }
            fun google(site: String) = "https://www.google.com/search?q=" + Urls.encode("site:$site $brand $ref")
            return listOf(
                DatabaseLink("WatchBase", "Reference database: calibres, dimensions, variants", google("watchbase.com")),
                DatabaseLink("WatchCharts", "Market price history and index data", google("watchcharts.com")),
                DatabaseLink("Wikipedia", "History of the model line", "https://en.wikipedia.org/w/index.php?search=" + Urls.encode("$brand $model")),
            )
        }
    }
}
