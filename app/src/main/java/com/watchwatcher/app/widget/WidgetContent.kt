package com.watchwatcher.app.widget

import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.db.WearEntity

/** A watch shown on the home screen widget. */
data class WidgetWatch(val itemId: Long, val name: String)

/** The best price on a Wanted watch, when it's on sale or at the target price. */
data class WidgetDeal(
    val name: String,
    val price: Double,
    val currency: String,
    val seller: String?,
    val discountPercent: Int?,
    val atTarget: Boolean,
)

/** What the widget shows: today's watch (or one to wear), and the best deal on the Wanted list. */
data class WidgetContent(
    val wearing: WidgetWatch? = null,
    val suggestion: WidgetWatch? = null,
    val suggestionReason: String? = null,
    val deal: WidgetDeal? = null,
    val owned: Int = 0,
    val wanted: Int = 0,
)

object WidgetPicker {

    fun content(
        items: List<CollectionItemEntity>,
        wears: List<WearEntity>,
        trackers: List<PriceTrackerEntity>,
        offers: List<PriceOfferEntity>,
        today: Long,
    ): WidgetContent {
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

        return WidgetContent(
            wearing = wearing?.let { WidgetWatch(it.id, name(it)) },
            suggestion = suggestion?.let { WidgetWatch(it.id, name(it)) },
            suggestionReason = reason,
            deal = bestDeal(wanted, trackers, offers),
            owned = owned.size,
            wanted = wanted.size,
        )
    }

    /** The Wanted watch with the biggest sale, or one at its target price. Null when nothing is a deal. */
    fun bestDeal(wanted: List<CollectionItemEntity>, trackers: List<PriceTrackerEntity>, offers: List<PriceOfferEntity>): WidgetDeal? {
        val offersBy = offers.filter { it.reputable }.groupBy { it.trackerId }
        return wanted.mapNotNull { item ->
            val tracker = trackers.firstOrNull { it.collectionItemId == item.id }
                ?: item.catalogId?.let { id -> trackers.firstOrNull { it.catalogId == id } }
                ?: return@mapNotNull null
            val best = offersBy[tracker.id]?.minByOrNull { it.price }
            val price = best?.price ?: tracker.lastBestPrice ?: return@mapNotNull null
            val discount = best?.discountPercent?.takeIf { it > 0 }
            val atTarget = tracker.targetPrice?.let { price <= it } == true
            if (discount == null && !atTarget) return@mapNotNull null
            WidgetDeal(
                name = name(item),
                price = price,
                currency = best?.currency ?: tracker.currency,
                seller = best?.seller ?: best?.sourceName ?: tracker.lastBestSource,
                discountPercent = discount,
                atTarget = atTarget,
            )
        }.maxWithOrNull(compareBy<WidgetDeal>({ it.discountPercent ?: 0 }, { it.atTarget }))
    }

    private fun name(item: CollectionItemEntity): String = item.displayName

    private fun daysAgo(days: Long): String = when {
        days <= 1L -> "Worn yesterday"
        days < 60 -> "Last worn $days days ago"
        else -> "Last worn ${days / 30} months ago"
    }
}
