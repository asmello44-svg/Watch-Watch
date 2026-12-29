package com.watchwatcher.app.data.price

import com.watchwatcher.app.data.preowned.StatedReference
import com.watchwatcher.app.data.catalog.CatalogRepository
import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.specs.Manufacturers
import com.watchwatcher.app.data.db.ConditionFilter
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.specs.StructuredDataExtractor
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Google Shopping results through SerpApi: one query covers many retailers' websites. Marketplace
 * listings are dropped here, and the repository keeps only offers from reputable shops.
 * Needs a SerpApi key.
 */
class SerpApiShoppingSource(private val http: Http) : PriceSource {
    override val id = "google_shopping"
    override val displayName = "Google Shopping"

    override fun isConfigured(ctx: PriceSourceContext) = ctx.serpApiKey.isNotBlank()

    override suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer> {
        val q = buildString {
            append(query.text)
            if (query.condition == ConditionFilter.PRE_OWNED) append(" pre-owned")
        }
        // Google Shopping prices in the country's currency, so search the country that uses the tracker's currency.
        val (country, currency) = countryFor(query.currency)
        val url = "https://serpapi.com/search.json?engine=google_shopping&gl=$country&hl=en&num=60" +
            "&q=${Urls.encode(q)}&api_key=${Urls.encode(ctx.serpApiKey)}"
        val response = Http.json.decodeFromString(SerpResponse.serializer(), http.get(url))
        response.error?.let { throw IllegalStateException(it) }
        return response.shopping_results.orEmpty().mapNotNull { r ->
            val price = r.extracted_price ?: StructuredDataExtractor.parsePrice(r.price) ?: return@mapNotNull null
            val link = r.link ?: r.product_link ?: return@mapNotNull null
            val condition = r.second_hand_condition
            if (query.condition == ConditionFilter.NEW && condition != null) return@mapNotNull null
            if (Shops.isMarketplace(r.source, link)) return@mapNotNull null
            FoundOffer(
                sourceId = id,
                sourceName = displayName,
                seller = r.source,
                title = r.title ?: return@mapNotNull null,
                price = price,
                originalPrice = r.extracted_old_price ?: StructuredDataExtractor.parsePrice(r.old_price),
                currency = currency,
                condition = condition ?: "New",
                url = link,
                imageUrl = r.thumbnail,
            )
        }
    }

    companion object {
        private val COUNTRIES = mapOf(
            "USD" to "us", "EUR" to "de", "GBP" to "uk", "CHF" to "ch", "JPY" to "jp",
            "AUD" to "au", "CAD" to "ca", "HKD" to "hk", "SGD" to "sg",
        )

        /** Google Shopping country for a currency, and the currency its prices are in. Unknown currencies search the US. */
        fun countryFor(currency: String): Pair<String, String> =
            COUNTRIES[currency.uppercase()]?.let { it to currency.uppercase() } ?: ("us" to "USD")
    }

    @Serializable private data class SerpResponse(val shopping_results: List<SerpResult>? = null, val error: String? = null)
    @Serializable private data class SerpResult(
        val title: String? = null,
        val link: String? = null,
        val product_link: String? = null,
        val source: String? = null,
        val price: String? = null,
        val extracted_price: Double? = null,
        val old_price: String? = null,
        val extracted_old_price: Double? = null,
        val thumbnail: String? = null,
        val second_hand_condition: String? = null,
    )
}

/**
 * Shop websites running on Shopify expose a public product search (`/search/suggest.json`).
 * Covers featured directory shops (Henne Jewelers) and shop domains the user adds in Settings.
 * Shops that aren't on Shopify simply return nothing.
 */
class ShopSiteSource(private val http: Http) : PriceSource {
    override val id = "shops"
    override val displayName = "Shop websites"

    override fun isConfigured(ctx: PriceSourceContext) = ctx.shopSites.isNotEmpty()

    override suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer> = coroutineScope {
        // A brand's own store is only asked about that brand's watches.
        val sites = if (query.condition == ConditionFilter.NEW) ctx.shopSites.filterNot { it.preOwned } else ctx.shopSites
        sites.filter { it.brand == null || SearchNormalizer.normalize(it.brand) == SearchNormalizer.normalize(query.brand) }.map { site ->
            async { runCatching { searchShop(site, query, ctx.officialUrl) }.getOrDefault(emptyList()) }
        }.flatMap { it.await() }
    }

    private suspend fun searchShop(site: ShopSite, query: PriceQuery, officialUrl: String?): List<FoundOffer> {
        val host = hostOf(site)
        val page = officialUrl?.takeIf { site.brand != null }?.let(CatalogRepository::productHandle)
        // The reference alone finds the exact watch at most shops. Some shops only store it in a form their
        // search can't match (Omega's "310.30.42.50.01.001" kept as "O31030425001001"), so if nothing comes
        // back, search by brand and model; the relevance check still requires the reference.
        val byModel = listOf(query.brand, query.model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { query.text }
        // A brand's own store doesn't name itself in its listings, so search it by model.
        val searches = if (site.brand != null) listOf(query.reference, query.model).filter { it.isNotBlank() }.distinct().ifEmpty { listOf(query.text) }
        else listOf(query.reference.ifBlank { query.text }, byModel).distinct()
        var found = Suggested(emptyList(), null)
        for (term in searches) {
            found = suggest(host, term)
            if (found.products.isNotEmpty()) break
        }
        val products = found.products
        if (products.isEmpty()) return emptyList()
        // A store that sells abroad converts its prices and says which currency it used. If it doesn't say,
        // use its home currency; for a shop the user added, the one the user shops in.
        val currency = found.currency ?: site.currency ?: query.currency
        return products.mapNotNull { p ->
            val offer = toOffer(p, site, host, currency, query.brand) ?: return@mapNotNull null
            // A brand's own search often leaves out the reference. Its page for this very watch is still the right one.
            val sameProduct = page != null && CatalogRepository.productHandle(offer.url) == page
            if (sameProduct) offer.copy(matchText = (listOf(offer.matchText) + query.requiredTerms).joinToString(" ")) else offer
        }.filter { offer ->
            when (query.condition) {
                ConditionFilter.NEW -> !offer.isPreOwned
                ConditionFilter.PRE_OWNED -> offer.isPreOwned
                ConditionFilter.ANY -> true
            }
        }
    }

    /**
     * Watches the shops list for a free-text search, for the Search screen. Straps, jewellery and
     * listings that don't contain every word searched for are left out.
     */
    suspend fun browse(term: String, sites: List<ShopSite>, fallbackCurrency: String, perShop: Int = 4): List<FoundOffer> = coroutineScope {
        val words = SearchNormalizer.tokens(term).map(SearchNormalizer::compact).filter { it.isNotEmpty() }
        sites.map { site ->
            async {
                runCatching {
                    val host = hostOf(site)
                    val found = suggest(host, term)
                    val products = found.products.filter(::isWatch)
                    if (products.isEmpty()) return@runCatching emptyList()
                    val currency = found.currency ?: site.currency ?: fallbackCurrency
                    products.mapNotNull { toOffer(it, site, host, currency, brandHint = null) }
                        .filter { offer ->
                            val text = SearchNormalizer.compact("${offer.title} ${offer.matchText}")
                            words.all { text.contains(it) } && !OfferFilter.isAccessory(offer.title)
                        }
                        .take(perShop)
                }.getOrDefault(emptyList())
            }
        }.flatMap { it.await() }
    }

    private fun hostOf(site: ShopSite): String {
        val domain = site.domain.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        return if (domain.count { it == '.' } == 1) "www.$domain" else domain
    }

    /** A product from a Shopify search, or null when it is sold out or incomplete. */
    private fun toOffer(p: JsonObject, site: ShopSite, host: String, currency: String, brandHint: String?): FoundOffer? {
        if (p.string("available") == "false") return null
        val price = StructuredDataExtractor.parsePrice(p.string("price")) ?: return null
        val compareAt = StructuredDataExtractor.parsePrice(p.string("compare_at_price_max"))?.takeIf { it > price }
        val path = p.string("url") ?: return null
        val image = (p["image"] as? JsonPrimitive)?.contentOrNull
            ?: ((p["featured_image"] as? JsonObject)?.string("url"))
        val title = p.string("title") ?: return null
        val vendor = p.string("vendor").orEmpty()
        val tags = (p["tags"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val skus = (p["variants"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.string("sku") }
        // Shops often drop the brand from the title ("Black Bay 58 GMT"). The vendor is only added when it is
        // a watch brand: Henne lists pre-owned Rolex under "Rolex Certified Pre-Owned".
        val brand = site.brand
            ?: brandHint?.takeIf { vendor.equals(it, ignoreCase = true) }
            ?: Manufacturers.forBrand(vendor)?.brand?.takeIf { vendor.isNotBlank() }
        val shownTitle = if (brand == null || title.contains(brand, ignoreCase = true)) title else "$brand $title"
        // Louis Anthony files certified pre-owned Rolex under the vendor "RolexCPO"; the handle often says so too.
        val preOwned = site.preOwned || PRE_OWNED_WORDS.containsMatchIn("$vendor $title ${p.string("handle").orEmpty()} ${tags.joinToString(" ")}")
        return FoundOffer(
            sourceId = id,
            sourceName = site.name,
            seller = site.name,
            title = shownTitle,
            price = price,
            originalPrice = compareAt,
            currency = currency,
            condition = if (preOwned) Condition.PRE_OWNED else null,
            url = if (path.startsWith("http")) path else "https://$host${path.substringBefore('?')}",
            imageUrl = image?.let { if (it.startsWith("//")) "https:$it" else it },
            trustedBySource = site.userAdded,
            trustNote = if (site.userAdded) "Your shop" else null,
            // Pre-owned shops name the reference only in the description, among others it's compared with.
            matchText = (listOfNotNull(site.brand, vendor, p.string("handle").orEmpty(), if (site.preOwned) StatedReference.find(p.string("body")) else null) + tags + skus)
                .joinToString(" "),
        )
    }

    /** A watch rather than a strap or a piece of jewellery: by the shop's product type, or a watch brand as vendor. */
    private fun isWatch(p: JsonObject): Boolean {
        val type = p.string("type").orEmpty()
        return when {
            type.contains("watch", ignoreCase = true) -> true
            ACCESSORY_TYPES.containsMatchIn(type) -> false
            else -> Manufacturers.forBrand(p.string("vendor").orEmpty()) != null && p.string("vendor").orEmpty().isNotBlank()
        }
    }

    /** Products a store's search suggests, and the currency their prices are in when the store says. */
    private class Suggested(val products: List<JsonObject>, val currency: String?)

    private suspend fun suggest(host: String, term: String): Suggested {
        val url = "https://$host/search/suggest.json?q=${Urls.encode(term)}&resources%5Btype%5D=product&resources%5Blimit%5D=10"
        val response = http.fetch(url)
        val root = Http.json.parseToJsonElement(response.body) as? JsonObject ?: return Suggested(emptyList(), null)
        val products = (((root["resources"] as? JsonObject)?.get("results") as? JsonObject)?.get("products") as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
        return Suggested(products, ShopifyCurrency.fromHeaders(response.headers))
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    companion object {
        private val PRE_OWNED_WORDS = Regex("pre-?owned|\\bestate\\b|second[- ]hand|cpo\\b", RegexOption.IGNORE_CASE)
        private val ACCESSORY_TYPES = Regex("strap|band|bracelet|buckle|clasp|jewel|accessor|winder|\\bbox|gift|tool|\\brings?\\b|necklace|earring", RegexOption.IGNORE_CASE)
    }
}

/**
 * The brand's own website: reads the official retail price from the watch's product page
 * (schema.org data), when the brand publishes one. No key needed.
 */
class OfficialBoutiqueSource(private val http: Http) : PriceSource {
    override val id = "official"
    override val displayName = "Official brand sites"

    override fun isConfigured(ctx: PriceSourceContext) = ctx.officialUrl != null

    override suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer> {
        val url = ctx.officialUrl ?: return emptyList()
        if (query.condition == ConditionFilter.PRE_OWNED) return emptyList()
        val product = StructuredDataExtractor.extract(http.get(url), url)
        val price = product.price ?: return emptyList()
        if (product.availability?.contains("Discontinued", true) == true) return emptyList()
        return listOf(
            FoundOffer(
                sourceId = id,
                sourceName = displayName,
                seller = "${query.brand} boutique",
                title = product.name ?: "${query.brand} ${query.model}",
                price = price,
                originalPrice = product.originalPrice,
                currency = product.currency ?: query.currency,
                condition = "New",
                url = url,
                imageUrl = product.imageUrl,
                trustedBySource = true,
                trustNote = "Official ${query.brand} retail price",
            ),
        )
    }
}

/** Re-reads specific shop product pages the user pinned (any shop using schema.org data). */
class ListingPageSource(private val http: Http) : PriceSource {
    override val id = "listings"
    override val displayName = "Tracked listings"

    override fun isConfigured(ctx: PriceSourceContext) = ctx.trackedUrls.isNotEmpty()

    override suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer> = coroutineScope {
        ctx.trackedUrls.map { url ->
            async {
                runCatching {
                    if (Shops.isMarketplace(null, url)) return@runCatching null
                    val product = StructuredDataExtractor.extract(http.get(url), url)
                    val price = product.price ?: return@runCatching null
                    if (product.availability?.contains("OutOfStock", true) == true || product.availability?.contains("SoldOut", true) == true) return@runCatching null
                    val host = Urls.host(url) ?: url
                    val shop = Shops.match(null, url)
                    FoundOffer(
                        sourceId = id,
                        sourceName = shop?.name ?: host,
                        seller = shop?.name ?: host,
                        title = product.name ?: query.text,
                        price = price,
                        originalPrice = product.originalPrice,
                        currency = product.currency ?: query.currency,
                        condition = null,
                        url = url,
                        imageUrl = product.imageUrl,
                        // A shop page the user pinned themselves (marketplaces are refused above).
                        trustedBySource = true,
                        trustNote = shop?.let { "${it.name} · ${it.label}" } ?: "Shop page you pinned",
                    )
                }.getOrNull()
            }
        }.mapNotNull { it.await() }
    }
}
