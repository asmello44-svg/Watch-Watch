package com.watchwatcher.app.data.price

import com.watchwatcher.app.data.net.Urls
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
        val response = Http.json.decodeFromString(SerpResponse.serializer(), http.get(url, asBrowser = false))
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

    /** Store currency by host, read once from Shopify's cart endpoint. */
    private val currencies = java.util.concurrent.ConcurrentHashMap<String, String>()

    override fun isConfigured(ctx: PriceSourceContext) = ctx.shopSites.isNotEmpty()

    override suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer> = coroutineScope {
        ctx.shopSites.map { site ->
            async { runCatching { searchShop(site, query) }.getOrDefault(emptyList()) }
        }.flatMap { it.await() }
    }

    private suspend fun searchShop(site: ShopSite, query: PriceQuery): List<FoundOffer> {
        val domain = site.domain.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        val host = if (domain.count { it == '.' } == 1) "www.$domain" else domain
        // The reference alone finds the exact watch at most shops. Some shops only store it in a form their
        // search can't match (Omega's "310.30.42.50.01.001" kept as "O31030425001001"), so if nothing comes
        // back, search by brand and model; the relevance check still requires the reference.
        val byModel = listOf(query.brand, query.model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { query.text }
        val searches = listOf(query.reference.ifBlank { query.text }, byModel).distinct()
        var products = emptyList<kotlinx.serialization.json.JsonElement>()
        for (term in searches) {
            products = suggest(host, term)
            if (products.isNotEmpty()) break
        }
        if (products.isEmpty()) return emptyList()
        // A shop the user added could price in any currency; if the shop won't say, assume the one the user shops in.
        val currency = site.currency ?: storeCurrency(host) ?: query.currency
        return products.mapNotNull { el ->
            val p = el as? JsonObject ?: return@mapNotNull null
            if (p.string("available") == "false") return@mapNotNull null
            val price = StructuredDataExtractor.parsePrice(p.string("price")) ?: return@mapNotNull null
            val compareAt = StructuredDataExtractor.parsePrice(p.string("compare_at_price_max"))?.takeIf { it > price }
            val path = p.string("url") ?: return@mapNotNull null
            val image = (p["image"] as? JsonPrimitive)?.contentOrNull
                ?: ((p["featured_image"] as? JsonObject)?.string("url"))
            val title = p.string("title") ?: return@mapNotNull null
            val vendor = p.string("vendor").orEmpty()
            val tags = (p["tags"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            val skus = (p["variants"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.string("sku") }
            FoundOffer(
                sourceId = id,
                sourceName = site.name,
                seller = site.name,
                // Shops often drop the brand from the title ("Black Bay 58 GMT").
                title = when {
                    vendor.isBlank() || title.contains(vendor, ignoreCase = true) -> title
                    vendor.equals(query.brand, ignoreCase = true) -> "${query.brand} $title"
                    else -> "$vendor $title"
                },
                price = price,
                originalPrice = compareAt,
                currency = currency,
                condition = null,
                url = if (path.startsWith("http")) path else "https://$host${path.substringBefore('?')}",
                imageUrl = image?.let { if (it.startsWith("//")) "https:$it" else it },
                trustedBySource = site.userAdded,
                trustNote = if (site.userAdded) "Your shop" else null,
                matchText = (listOf(vendor, p.string("handle").orEmpty()) + tags + skus).joinToString(" "),
            )
        }
    }

    private suspend fun suggest(host: String, term: String): List<kotlinx.serialization.json.JsonElement> {
        val url = "https://$host/search/suggest.json?q=${Urls.encode(term)}&resources%5Btype%5D=product&resources%5Blimit%5D=10"
        val root = Http.json.parseToJsonElement(http.get(url)) as? JsonObject ?: return emptyList()
        return (((root["resources"] as? JsonObject)?.get("results") as? JsonObject)?.get("products") as? JsonArray).orEmpty()
    }

    private suspend fun storeCurrency(host: String): String? {
        currencies[host]?.let { return it }
        val cart = runCatching { Http.json.parseToJsonElement(http.get("https://$host/cart.js")) as? JsonObject }.getOrNull()
        val code = cart?.string("currency")?.uppercase()?.takeIf { it.length == 3 && it.all(Char::isLetter) } ?: return null
        currencies[host] = code
        return code
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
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
                        trustNote = shop?.let { "${it.name} · ${it.type.label}" } ?: "Shop page you pinned",
                    )
                }.getOrNull()
            }
        }.mapNotNull { it.await() }
    }
}
