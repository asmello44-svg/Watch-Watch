package com.watchwatcher.app.widget

import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.db.WearEntity

/** A watch shown on a home screen widget. */
data class WidgetWatch(val itemId: Long, val name: String, val brand: String = "", val imageUrl: String? = null)

/** The best price on a Wanted watch, when it's on sale or at the target price. */
data class WidgetDeal(
    val name: String,
    val price: Double,
    val currency: String,
    val seller: String?,
    val discountPercent: Int?,
    val atTarget: Boolean,
    val itemId: Long = 0,
    val brand: String = "",
    val imageUrl: String? = null,
) {
    /** On sale, or at the user's target price. */
    val isDeal: Boolean get() = discountPercent != null || atTarget
}

/** What the widget shows: today's watch (or one to wear), and the best deal on the Wanted list. */
data class WidgetContent(
    val wearing: WidgetWatch? = null,
    val suggestion: WidgetWatch? = null,
    val suggestionReason: String? = null,
    val deal: WidgetDeal? = null,
    val owned: Int = 0,
    val wanted: Int = 0,
    /** Wanted watches with a known price: deals first (biggest sale first), then the cheapest. */
    val prices: List<WidgetDeal> = emptyList(),
    /** What the owned watches are worth (estimated value, else price paid); null when none has a price. */
    val collectionValue: Double? = null,
    val currency: String = "USD",
    /** Days with a watch logged in the last 30 days. */
    val wornDays30: Int = 0,
) {
    /** Pictures the widgets may show, so they can be loaded ahead of drawing. */
    val imageUrls: List<String> get() =
        (listOfNotNull(wearing?.imageUrl, suggestion?.imageUrl, deal?.imageUrl) + prices.mapNotNull { it.imageUrl }).distinct()
}

object WidgetPicker {

    fun content(
        items: List<CollectionItemEntity>,
        wears: List<WearEntity>,
        trackers: List<PriceTrackerEntity>,
        offers: List<PriceOfferEntity>,
        today: Long,
        pictures: Map<String, String> = emptyMap(),
        currency: String = "USD",
    ): WidgetContent {
        fun picture(item: CollectionItemEntity) = item.imageUri?.takeIf { it.isNotBlank() } ?: item.catalogId?.let(pictures::get)
        fun watch(item: CollectionItemEntity) = WidgetWatch(item.id, name(item), item.brand, picture(item))
        val owned = items.filter { it.status == OwnershipStatus.OWNED }
        val wanted = items.filter { it.status == OwnershipStatus.WISHLIST }
        val ownedIds = owned.map { it.id }.toSet()
        val wearingId = wears.filter { it.day == today && it.itemId in ownedIds }.maxByOrNull { it.id }?.itemId
        val wearing = owned.firstOrNull { it.id == wearingId }

        var suggestion: CollectionItemEntity? = null
        var reason: String? = null
        if (wearing == null && owned.isNotEmpty()) {
            val lastWorn = wears.groupBy { it.itemId }.mapValues { (_, w) -> w.maxOf { it.day } }
            // A watch never worn comes first, then the one worn longest ago.
            suggestion = owned.minWith(compareBy<CollectionItemEntity>({ lastWorn[it.id] ?: Long.MIN_VALUE }, { it.addedAt }))
            reason = lastWorn[suggestion.id]?.let { daysAgo(today - it) } ?: "Not worn yet"
        }

        val prices = wantedPrices(wanted, trackers, offers).map { it.copy(imageUrl = wanted.firstOrNull { w -> w.id == it.itemId }?.let(::picture)) }
        val values = owned.mapNotNull { it.estimatedValue ?: it.purchasePrice }
        return WidgetContent(
            wearing = wearing?.let(::watch),
            suggestion = suggestion?.let(::watch),
            suggestionReason = reason,
            deal = prices.firstOrNull { it.isDeal },
            owned = owned.size,
            wanted = wanted.size,
            prices = prices,
            collectionValue = values.takeIf { it.isNotEmpty() }?.sum(),
            currency = currency,
            wornDays30 = wears.filter { it.itemId in ownedIds && it.day in (today - 29)..today }.map { it.day }.distinct().size,
        )
    }

    /** Every Wanted watch with a known price: deals first, biggest sale first, then by price. */
    fun wantedPrices(wanted: List<CollectionItemEntity>, trackers: List<PriceTrackerEntity>, offers: List<PriceOfferEntity>): List<WidgetDeal> {
        val offersBy = offers.filter { it.reputable }.groupBy { it.trackerId }
        return wanted.mapNotNull { item ->
            val tracker = trackers.firstOrNull { it.collectionItemId == item.id }
                ?: item.catalogId?.let { id -> trackers.firstOrNull { it.catalogId == id } }
                ?: return@mapNotNull null
            val best = offersBy[tracker.id]?.minByOrNull { it.price }
            val price = best?.price ?: tracker.lastBestPrice ?: return@mapNotNull null
            WidgetDeal(
                name = name(item),
                price = price,
                currency = best?.currency ?: tracker.currency,
                seller = best?.seller ?: best?.sourceName ?: tracker.lastBestSource,
                discountPercent = best?.discountPercent?.takeIf { it > 0 },
                atTarget = tracker.targetPrice?.let { price <= it } == true,
                itemId = item.id,
                brand = item.brand,
            )
        }.sortedWith(compareByDescending<WidgetDeal> { it.isDeal }.thenByDescending { it.discountPercent ?: 0 }.thenByDescending { it.atTarget }.thenBy { it.price })
    }

    /** The Wanted watch with the biggest sale, or one at its target price. Null when nothing is a deal. */
    fun bestDeal(wanted: List<CollectionItemEntity>, trackers: List<PriceTrackerEntity>, offers: List<PriceOfferEntity>): WidgetDeal? =
        wantedPrices(wanted, trackers, offers).firstOrNull { it.isDeal }

    private fun name(item: CollectionItemEntity): String = item.displayName

    private fun daysAgo(days: Long): String = when {
        days <= 1L -> "Worn yesterday"
        days < 60 -> "Last worn $days days ago"
        else -> "Last worn ${days / 30} months ago"
    }
}
