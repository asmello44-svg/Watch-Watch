package com.watchwatcher.app.data.specs

import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.catalog.CatalogRepository
import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.net.Http
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

sealed interface SpecsLookupResult {
    data class Found(val pageUrl: String, val product: ExtractedProduct, val updated: CatalogWatchEntity?) : SpecsLookupResult
    data class NotFound(val reason: String, val manualSearchUrl: String?) : SpecsLookupResult
}

/**
 * Pulls specifications for a watch directly from its manufacturer's website.
 *
 * Product pages are located through, in order:
 *  1. the page already linked to the catalog entry,
 *  2. the manufacturer's XML sitemaps (published for search engines, so they are stable and
 *     machine-readable), matched against the reference number.
 * When neither works the caller gets a search link to find the page by hand; the page can
 * then be shared into the app to import it.
 */
class ManufacturerSpecsService(
    private val http: Http,
    private val catalog: CatalogRepository,
) {

    suspend fun refresh(watch: CatalogWatchEntity): SpecsLookupResult {
        val manufacturer = Manufacturers.forBrand(watch.brand)
        val manualSearch = manualSearchUrl(watch, manufacturer)
        val candidates = buildList {
            watch.manufacturerUrl?.let { add(it) }
            if (manufacturer != null) {
                runCatching { findInSitemaps(manufacturer, watch) }.getOrNull()?.let { if (it !in this) add(it) }
            }
        }
        if (candidates.isEmpty()) {
            return SpecsLookupResult.NotFound(
                if (manufacturer == null) "We don't know ${watch.brand}'s official website yet."
                else "Couldn't locate this reference on ${manufacturer.domain}.",
                manualSearch,
            )
        }
        var lastError: String? = null
        for (url in candidates) {
            val product = runCatching { fetchProduct(url) }.onFailure { lastError = it.message }.getOrNull() ?: continue
            if (product.hasUsefulData) {
                val updated = catalog.applyManufacturerData(watch.id, product, url)
                return SpecsLookupResult.Found(url, product, updated)
            }
        }
        return SpecsLookupResult.NotFound(lastError ?: "The manufacturer page had no readable specifications.", manualSearch)
    }

    suspend fun fetchProduct(url: String): ExtractedProduct {
        val html = http.get(url)
        return StructuredDataExtractor.extract(html, url)
    }

    fun manualSearchUrl(watch: CatalogWatchEntity, manufacturer: Manufacturer? = Manufacturers.forBrand(watch.brand)): String {
        val terms = listOf(watch.reference.ifBlank { watch.model }).joinToString(" ")
        val q = if (manufacturer != null) "site:${manufacturer.domain} $terms" else "${watch.brand} $terms official"
        return "https://www.google.com/search?q=" + Urls.encode(q)
    }

    // ---- Sitemap discovery ----------------------------------------------------------------

    private suspend fun findInSitemaps(m: Manufacturer, watch: CatalogWatchEntity): String? {
        val refKey = SearchNormalizer.compact(watch.reference)
        val modelKeys = SearchNormalizer.tokens(watch.model).filter { it.length >= 3 }.map(SearchNormalizer::compact)
        if (refKey.length < 4 && modelKeys.isEmpty()) return null

        val roots = sitemapRoots(m)
        val queue = ArrayDeque(roots)
        val seen = HashSet<String>()
        var fetches = 0
        val matches = mutableListOf<String>()
        while (queue.isNotEmpty() && fetches < MAX_SITEMAP_FETCHES && matches.size < 20) {
            val url = queue.removeFirst()
            if (!seen.add(url)) continue
            fetches++
            val xml = runCatching { http.get(url, maxBytes = 10L * 1024 * 1024) }.getOrNull() ?: continue
            val doc = Jsoup.parse(xml, url, Parser.xmlParser())
            val childSitemaps = doc.select("sitemapindex > sitemap > loc").map { it.text().trim() }
            if (childSitemaps.isNotEmpty()) {
                childSitemaps
                    .filterNot { s -> SKIP_SITEMAP.any { s.contains(it, ignoreCase = true) } }
                    .sortedByDescending { sitemapPriority(it) }
                    .forEach { queue.addLast(it) }
                continue
            }
            doc.select("url > loc").asSequence().map { it.text().trim() }.filter { loc ->
                val key = SearchNormalizer.compact(loc)
                if (refKey.length >= 5) key.contains(refKey)
                else modelKeys.isNotEmpty() && modelKeys.all { key.contains(it) } && (refKey.isEmpty() || key.contains(refKey))
            }.forEach { matches += it }
        }
        return matches.maxByOrNull { localePriority(it) }
    }

    private suspend fun sitemapRoots(m: Manufacturer): List<String> {
        val fromRobots = runCatching { http.get("https://${m.domain}/robots.txt", maxBytes = 256 * 1024) }
            .getOrNull()
            ?.lineSequence()
            ?.filter { it.trim().startsWith("sitemap:", ignoreCase = true) }
            ?.map { it.substringAfter(':').trim() }
            ?.filter { it.startsWith("http") }
            ?.toList()
            .orEmpty()
        return (fromRobots + "https://${m.domain}/sitemap.xml").distinct().sortedByDescending { sitemapPriority(it) }
    }

    private fun sitemapPriority(url: String): Int {
        val u = url.lowercase()
        var p = 0
        if ("product" in u) p += 5
        if ("watch" in u) p += 4
        if ("en-us" in u || "en_us" in u || "/us/" in u) p += 3
        if ("/en" in u || "_en" in u || "-en" in u) p += 2
        if ("collection" in u || "model" in u) p += 1
        return p
    }

    private fun localePriority(url: String): Int {
        val u = url.lowercase()
        return when {
            "/en-us/" in u || "/us/en" in u || "/en_us/" in u -> 3
            "/en/" in u || "/en-gb/" in u || "/int/en" in u -> 2
            else -> 1
        }
    }

    companion object {
        private const val MAX_SITEMAP_FETCHES = 14
        private val SKIP_SITEMAP = listOf("image", "video", "blog", "news", "article", "store-locator", "stores", "retailer", "press")

        /** Quick check that a pasted string is a web page. */
        fun isWebUrl(text: String): Boolean = Regex("^https?://\\S+$").matches(text.trim())

        fun firstUrlIn(text: String): String? = Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', '"')
    }
}
