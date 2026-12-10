package com.watchwatch.app.data.price

import com.watchwatch.app.data.db.ConditionFilter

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
    /** Source-specific trust signal, e.g. eBay Authenticity Guarantee or top-rated seller. */
    val trustedBySource: Boolean = false,
    val trustNote: String? = null,
)

interface PriceSource {
    val id: String
    val displayName: String
    fun isConfigured(ctx: PriceSourceContext): Boolean
    suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer>
}

data class PriceSourceContext(
    val ebayClientId: String,
    val ebayClientSecret: String,
    val ebayMarketplace: String,
    val serpApiKey: String,
    val shopifyDealers: Set<String>,
    val trackedUrls: List<String>,
)

data class SourceStatus(val id: String, val name: String, val configured: Boolean, val description: String)
