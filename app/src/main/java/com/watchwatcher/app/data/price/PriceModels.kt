package com.watchwatcher.app.data.price

import com.watchwatcher.app.data.db.ConditionFilter

data class PriceQuery(
    val brand: String,
    val model: String,
    val reference: String,
    val text: String,
    val condition: ConditionFilter,
    val currency: String,
) {
    /** Words that a listing title must contain to count as the same watch. */
    val requiredTerms: List<String>
        get() = buildList {
            if (reference.isNotBlank()) add(reference) else {
                add(brand)
                addAll(model.split(' ').filter { it.length > 2 })
            }
        }
}

data class FoundOffer(
    val sourceId: String,
    val sourceName: String,
    val seller: String?,
    val title: String,
    val price: Double,
    val originalPrice: Double?,
    val currency: String,
    val condition: String?,
    val url: String,
    val imageUrl: String?,
    /** The source itself vouches for the seller (official brand site, a shop page the user pinned or added). */
    val trustedBySource: Boolean = false,
    val trustNote: String? = null,
    /**
     * Other text the shop publishes for this product (brand, product handle, tags). Shops often leave the
     * reference out of the title but put it here, so it counts when deciding whether it is the same watch.
     */
    val matchText: String = "",
)

interface PriceSource {
    val id: String
    val displayName: String
    fun isConfigured(ctx: PriceSourceContext): Boolean
    suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer>
}

data class PriceSourceContext(
    val serpApiKey: String,
    /** Shop websites to query directly (Shopify search). */
    val shopSites: List<ShopSite>,
    val trackedUrls: List<String>,
    /** The watch's page on the brand's official site, if known. */
    val officialUrl: String?,
)

/** A shop website to query. [currency] is null when unknown; the shop is then asked for it. */
data class ShopSite(
    val name: String,
    val domain: String,
    val userAdded: Boolean,
    val currency: String? = null,
    /** Set for a brand's own store: it only sells that brand, and its listings leave the brand out. */
    val brand: String? = null,
)

data class SourceStatus(val id: String, val name: String, val configured: Boolean, val description: String)
