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
        val url = "https://serpapi.com/search.json?engine=google_shopping&gl=us&hl=en&num=60" +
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
                currency = query.currency,
                condition = condition ?: "New",
                url = link,
                imageUrl = r.thumbnail,
            )
        }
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
        ctx.shopSites.map { site ->
            async { runCatching { searchShop(site, query) }.getOrDefault(emptyList()) }
        }.flatMap { it.await() }
    }

    private suspend fun searchShop(site: ShopSite, query: PriceQuery): List<FoundOffer> {
        val domain = site.domain.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        val host = if (domain.count { it == '.' } == 1) "www.$domain" else domain
        val url = "https://$host/search/suggest.json?q=${Urls.encode(query.text)}&resources%5Btype%5D=product&resources%5Blimit%5D=10"
        val root = Http.json.parseToJsonElement(http.get(url)) as? JsonObject ?: return emptyList()
        val products = (((root["resources"] as? JsonObject)?.get("results") as? JsonObject)?.get("products") as? JsonArray).orEmpty()
        return products.mapNotNull { el ->
            val p = el as? JsonObject ?: return@mapNotNull null
            if (p.string("available") == "false") return@mapNotNull null
            val price = StructuredDataExtractor.parsePrice(p.string("price")) ?: return@mapNotNull null
            val compareAt = StructuredDataExtractor.parsePrice(p.string("compare_at_price_max"))?.takeIf { it > price }
            val path = p.string("url") ?: return@mapNotNull null
            val image = (p["image"] as? JsonPrimitive)?.contentOrNull
                ?: ((p["featured_image"] as? JsonObject)?.string("url"))
            FoundOffer(
                sourceId = id,
                sourceName = site.name,
                seller = site.name,
                title = p.string("title") ?: return@mapNotNull null,
                price = price,
                originalPrice = compareAt,
                currency = query.currency,
                condition = null,
                url = if (path.startsWith("http")) path else "https://$host${path.substringBefore('?')}",
                imageUrl = image?.let { if (it.startsWith("//")) "https:$it" else it },
                trustedBySource = site.userAdded,
                trustNote = if (site.userAdded) "Your shop" else null,
            )
        }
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
