package com.watchwatch.app.data.price

import com.watchwatch.app.data.net.Urls
import android.util.Base64
import com.watchwatch.app.data.db.ConditionFilter
import com.watchwatch.app.data.net.Http
import com.watchwatch.app.data.specs.StructuredDataExtractor
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.FormBody
import okhttp3.Request

/**
 * eBay Browse API (official). Needs a free eBay developer "App ID" (client id) and
 * "Cert ID" (client secret). Results are limited to the Wristwatches category and each item's
 * Authenticity Guarantee / seller feedback is used as a trust signal.
 */
class EbayBrowseSource(private val http: Http) : PriceSource {
    override val id = "ebay"
    override val displayName = "eBay"

    private val mutex = Mutex()
    private var token: String? = null
    private var tokenExpiry = 0L

    override fun isConfigured(ctx: PriceSourceContext) = ctx.ebayClientId.isNotBlank() && ctx.ebayClientSecret.isNotBlank()

    private suspend fun accessToken(ctx: PriceSourceContext): String = mutex.withLock {
        token?.takeIf { System.currentTimeMillis() < tokenExpiry - 60_000 }?.let { return it }
        val basic = Base64.encodeToString("${ctx.ebayClientId}:${ctx.ebayClientSecret}".toByteArray(), Base64.NO_WRAP)
        val request = Request.Builder()
            .url("https://api.ebay.com/identity/v1/oauth2/token")
            .header("Authorization", "Basic $basic")
            .post(
                FormBody.Builder()
                    .add("grant_type", "client_credentials")
                    .add("scope", "https://api.ebay.com/oauth/api_scope")
                    .build(),
            )
            .build()
        val body = http.execute(request)
        val response = Http.json.decodeFromString(TokenResponse.serializer(), body)
        token = response.access_token
        tokenExpiry = System.currentTimeMillis() + response.expires_in * 1000L
        response.access_token
    }

    override suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer> {
        val filters = buildList {
            add("buyingOptions:{FIXED_PRICE}")
            when (query.condition) {
                ConditionFilter.NEW -> add("conditions:{NEW}")
                ConditionFilter.PRE_OWNED -> add("conditions:{USED}")
                ConditionFilter.ANY -> Unit
            }
            add("priceCurrency:${query.currency}")
        }.joinToString(",")
        val url = "https://api.ebay.com/buy/browse/v1/item_summary/search?q=${Urls.encode(query.text)}" +
            "&category_ids=31387&limit=50&filter=${Urls.encode(filters)}"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${accessToken(ctx)}")
            .header("X-EBAY-C-MARKETPLACE-ID", ctx.ebayMarketplace)
            .header("Accept", "application/json")
            .build()
        val response = Http.json.decodeFromString(EbaySearchResponse.serializer(), http.execute(request))
        return response.itemSummaries.orEmpty().mapNotNull { item ->
            val price = item.price?.value?.toDoubleOrNull() ?: return@mapNotNull null
            val authenticity = item.qualifiedPrograms.orEmpty().any { it.contains("AUTHENTICITY", true) }
            val feedback = item.seller?.feedbackPercentage?.toDoubleOrNull() ?: 0.0
            val score = item.seller?.feedbackScore ?: 0
            val topRated = item.topRatedBuyingExperience == true || (feedback >= 99.5 && score >= 1000)
            FoundOffer(
                sourceId = id,
                sourceName = displayName,
                seller = item.seller?.username,
                title = item.title ?: return@mapNotNull null,
                price = price,
                originalPrice = item.marketingPrice?.originalPrice?.value?.toDoubleOrNull(),
                currency = item.price.currency ?: query.currency,
                condition = item.condition,
                url = item.itemWebUrl ?: return@mapNotNull null,
                imageUrl = item.image?.imageUrl,
                trustedBySource = authenticity || topRated,
                trustNote = when {
                    authenticity -> "eBay Authenticity Guarantee"
                    topRated -> "Top-rated seller ($feedback% · $score ratings)"
                    else -> "Seller feedback $feedback% · $score"
                },
            )
        }
    }

    @Serializable private data class TokenResponse(val access_token: String, val expires_in: Long = 7200)
    @Serializable private data class EbaySearchResponse(val itemSummaries: List<EbayItem>? = null)
    @Serializable private data class EbayItem(
        val title: String? = null,
        val price: EbayAmount? = null,
        val marketingPrice: EbayMarketingPrice? = null,
        val itemWebUrl: String? = null,
        val image: EbayImage? = null,
        val seller: EbaySeller? = null,
        val condition: String? = null,
        val qualifiedPrograms: List<String>? = null,
        val topRatedBuyingExperience: Boolean? = null,
    )
    @Serializable private data class EbayAmount(val value: String? = null, val currency: String? = null)
    @Serializable private data class EbayMarketingPrice(val originalPrice: EbayAmount? = null)
    @Serializable private data class EbayImage(val imageUrl: String? = null)
    @Serializable private data class EbaySeller(val username: String? = null, val feedbackPercentage: String? = null, val feedbackScore: Int? = null)
}

/**
 * Google Shopping results through SerpApi: one query scans offers from across the web
 * (authorized dealers, grey-market retailers, pre-owned specialists). Needs a SerpApi key.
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
 * Dealers running on Shopify expose a public product search (`/search/suggest.json`).
 * Users add the dealer domains they trust in Settings.
 */
class ShopifyDealerSource(private val http: Http) : PriceSource {
    override val id = "dealers"
    override val displayName = "Your dealers"

    override fun isConfigured(ctx: PriceSourceContext) = ctx.shopifyDealers.isNotEmpty()

    override suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer> = coroutineScope {
        ctx.shopifyDealers.map { domain ->
            async { runCatching { searchDealer(domain.trim().removePrefix("https://").trimEnd('/'), query) }.getOrDefault(emptyList()) }
        }.flatMap { it.await() }
    }

    private suspend fun searchDealer(domain: String, query: PriceQuery): List<FoundOffer> {
        val url = "https://$domain/search/suggest.json?q=${Urls.encode(query.text)}&resources%5Btype%5D=product&resources%5Blimit%5D=10"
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
                sourceName = domain.removePrefix("www."),
                seller = domain.removePrefix("www."),
                title = p.string("title") ?: return@mapNotNull null,
                price = price,
                originalPrice = compareAt,
                currency = query.currency,
                condition = null,
                url = if (path.startsWith("http")) path else "https://$domain$path",
                imageUrl = image?.let { if (it.startsWith("//")) "https:$it" else it },
                trustedBySource = true,
                trustNote = "Dealer you added",
            )
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}

/** Re-reads specific product pages the user is tracking (any retailer using schema.org data). */
class ListingPageSource(private val http: Http) : PriceSource {
    override val id = "listings"
    override val displayName = "Tracked listings"

    override fun isConfigured(ctx: PriceSourceContext) = ctx.trackedUrls.isNotEmpty()

    override suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer> = coroutineScope {
        ctx.trackedUrls.map { url ->
            async {
                runCatching {
                    val product = StructuredDataExtractor.extract(http.get(url), url)
                    val price = product.price ?: return@runCatching null
                    if (product.availability?.contains("OutOfStock", true) == true || product.availability?.contains("SoldOut", true) == true) return@runCatching null
                    val host = Urls.host(url) ?: url
                    FoundOffer(
                        sourceId = id,
                        sourceName = host,
                        seller = host,
                        title = product.name ?: query.text,
                        price = price,
                        originalPrice = product.originalPrice,
                        currency = product.currency ?: query.currency,
                        condition = null,
                        url = url,
                        imageUrl = product.imageUrl,
                        trustNote = "Listing you're tracking",
                    )
                }.getOrNull()
            }
        }.mapNotNull { it.await() }
    }
}
