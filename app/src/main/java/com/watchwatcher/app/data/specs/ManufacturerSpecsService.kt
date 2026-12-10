package com.watchwatcher.app.data.specs

import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.catalog.CatalogRepository
import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.net.Http
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/** A picture of a watch on its manufacturer's website, and the product page it was found on. */
data class ManufacturerImage(val imageUrl: String, val pageUrl: String)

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

    /**
     * Finds a picture of [watch] on its manufacturer's product page (the page's schema.org product image, or
     * the picture it shares to social media). Looks at the page already linked to the watch, then, when
     * [searchSitemaps] is true, the brand's sitemaps (several downloads, so callers allow it on Wi-Fi).
     * Returns null when no picture was found. Throws an [java.io.IOException] when no page could be loaded at
     * all (offline, say), so the caller can try again later rather than give up on the watch.
     */
    suspend fun findImage(watch: CatalogWatchEntity, searchSitemaps: Boolean): ManufacturerImage? {
        val manufacturer = Manufacturers.forBrand(watch.brand)
        val candidates = buildList {
            watch.manufacturerUrl?.let { add(it) }
            if (searchSitemaps && manufacturer != null) {
                findInSitemaps(manufacturer, watch)?.let { if (it !in this) add(it) }
            }
        }
        var loaded = false
        var failure: java.io.IOException? = null
        for (page in candidates) {
            val product = try {
                fetchProduct(page)
            } catch (e: com.watchwatcher.app.data.net.HttpException) {
                loaded = true // the site answered; this page just isn't there (any more)
                continue
            } catch (e: java.io.IOException) {
                failure = e
                continue
            }
            loaded = true
            product.imageUrl?.takeIf(::looksLikeWatchPicture)?.let { return ManufacturerImage(it, page) }
        }
        if (!loaded && failure != null) throw failure
        return null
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

    /** Pages listed in each brand's sitemaps, kept for an hour so a batch of lookups reads each brand's once. */
    private val sitemapCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<String>>>()

    private suspend fun findInSitemaps(m: Manufacturer, watch: CatalogWatchEntity): String? {
        if (!canMatch(watch)) return null
        return matchProductPage(sitemapPages(m), watch)
    }

    private suspend fun sitemapPages(m: Manufacturer): List<String> {
        val now = System.currentTimeMillis()
        sitemapCache[m.domain]?.let { (at, pages) -> if (now - at < SITEMAP_CACHE_MS) return pages }
        val queue = ArrayDeque(sitemapRoots(m))
        val seen = HashSet<String>()
        val pages = ArrayList<String>()
        var fetches = 0
        var read = 0
        var failure: java.io.IOException? = null
        while (queue.isNotEmpty() && fetches < MAX_SITEMAP_FETCHES && pages.size < MAX_SITEMAP_PAGES) {
            val url = queue.removeFirst()
            if (!seen.add(url)) continue
            fetches++
            val xml = try {
                http.get(url, maxBytes = 10L * 1024 * 1024)
            } catch (e: java.io.IOException) {
                failure = e
                continue
            }
            read++
            val doc = Jsoup.parse(xml, url, Parser.xmlParser())
            val childSitemaps = doc.select("sitemapindex > sitemap > loc").map { it.text().trim() }
            if (childSitemaps.isNotEmpty()) {
                childSitemaps
                    .filterNot { s -> SKIP_SITEMAP.any { s.contains(it, ignoreCase = true) } }
                    .sortedByDescending { sitemapPriority(it) }
                    .forEach { queue.addLast(it) }
                continue
            }
            // Only pages that could be a product (a reference number has digits) are worth keeping.
            doc.select("url > loc").forEach { loc -> loc.text().trim().takeIf { it.any(Char::isDigit) }?.let(pages::add) }
        }
        // Not one sitemap could be downloaded: the site was unreachable, which says nothing about the watch.
        if (read == 0 && failure != null && failure !is com.watchwatcher.app.data.net.HttpException) throw failure
        if (pages.isNotEmpty()) sitemapCache[m.domain] = now to pages
        return pages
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

    private fun canMatch(watch: CatalogWatchEntity): Boolean {
        val refKey = SearchNormalizer.compact(watch.reference)
        return refKey.length >= 4 || SearchNormalizer.tokens(watch.model).any { it.length >= 3 }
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

    companion object {
        private const val MAX_SITEMAP_FETCHES = 14
        private const val MAX_SITEMAP_PAGES = 60_000
        private const val SITEMAP_CACHE_MS = 60L * 60 * 1000

        /**
         * The brand's page for [watch] among sitemap pages: its reference in the address, or for short
         * references every word of the model name too. English pages, US first, win over other languages.
         */
        fun matchProductPage(pages: List<String>, watch: CatalogWatchEntity): String? {
            val refKey = SearchNormalizer.compact(watch.reference)
            val modelKeys = SearchNormalizer.tokens(watch.model).filter { it.length >= 3 }.map(SearchNormalizer::compact)
            if (refKey.length < 4 && modelKeys.isEmpty()) return null
            return pages.filter { loc ->
                val key = SearchNormalizer.compact(loc)
                if (refKey.length >= 5) key.contains(refKey)
                else modelKeys.isNotEmpty() && modelKeys.all { key.contains(it) } && (refKey.isEmpty() || key.contains(refKey))
            }.maxByOrNull { localePriority(it) }
        }

        private fun localePriority(url: String): Int {
            val u = url.lowercase()
            return when {
                "/en-us/" in u || "/us/en" in u || "/en_us/" in u -> 3
                "/en/" in u || "/en-gb/" in u || "/int/en" in u -> 2
                else -> 1
            }
        }

        /** Rules out site logos, icons and placeholders that some pages offer as their picture. */
        fun looksLikeWatchPicture(url: String): Boolean {
            val u = url.lowercase()
            if (!u.startsWith("https://") && !u.startsWith("http://")) return false
            val path = u.substringBefore('?')
            return NOT_A_WATCH.none { it in path } && !path.endsWith(".svg") && !path.endsWith(".ico")
        }

        private val NOT_A_WATCH = listOf("logo", "favicon", "placeholder", "sprite", "icon-", "/icons/", "default-share", "default_share", "og-default")
        private val SKIP_SITEMAP = listOf("image", "video", "blog", "news", "article", "store-locator", "stores", "retailer", "press")

        /** Quick check that a pasted string is a web page. */
        fun isWebUrl(text: String): Boolean = Regex("^https?://\\S+$").matches(text.trim())

        fun firstUrlIn(text: String): String? = Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', '"')
    }
}
