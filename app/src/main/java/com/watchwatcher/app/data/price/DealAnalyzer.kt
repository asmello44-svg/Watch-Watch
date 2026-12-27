package com.watchwatcher.app.data.price

import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity

/** Removes listings that are not actually the watch (straps, boxes, replicas...) and outliers. */
object OfferFilter {
    private val EXCLUDED_PHRASES = listOf(
        "box only", "empty box", "boxes only", "strap for", "straps for", "bracelet for", "band for",
        "for parts", "parts only", "not working", "dial only", "bezel insert", "insert for", "papers only",
        "manual only", "booklet", "replica", "homage", "inspired", "compatible with", "fits ", "case back only",
        "caseback only", "crown for", "link for", "links for", "buckle only", "clasp only", "watch winder",
        "display case", "poster", "sticker", "keychain", "screen protector", "watch roll", "pouch only",
        "hands only", "movement only", "spare", "aftermarket", "mod kit", "watch stand",
    )

    /** [matchText] is extra product text from the shop (see [FoundOffer.matchText]); only the title is checked for accessories. */
    fun isRelevant(title: String, query: PriceQuery, matchText: String = ""): Boolean {
        if (isAccessory(title)) return false
        val compactTitle = SearchNormalizer.compact("$title $matchText")
        return query.requiredTerms.all { term ->
            val key = SearchNormalizer.compact(term)
            key.isEmpty() || compactTitle.contains(key)
        }
    }

    /** A strap, box, part or replica rather than the watch itself. */
    fun isAccessory(title: String): Boolean {
        val t = title.lowercase()
        return EXCLUDED_PHRASES.any { t.contains(it) }
    }

    /** Drops listings priced far below the rest (usually accessories or scams). */
    fun withoutOutliers(offers: List<FoundOffer>): List<FoundOffer> {
        if (offers.size < 4) return offers
        val median = median(offers.map { it.price }) ?: return offers
        return offers.filter { it.price >= median * 0.35 && it.price <= median * 4 }
    }

    fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2 else sorted[mid]
    }
}

sealed interface DealEvent {
    val offer: PriceOfferEntity

    data class BelowTarget(override val offer: PriceOfferEntity, val target: Double) : DealEvent
    data class PriceDrop(override val offer: PriceOfferEntity, val previous: Double, val percent: Int) : DealEvent
    data class OnSale(override val offer: PriceOfferEntity, val percent: Int) : DealEvent
    data class NewLow(override val offer: PriceOfferEntity, val previousLow: Double) : DealEvent
}

/** Decides which price changes are worth a push notification. */
object DealAnalyzer {

    /**
     * @param best cheapest offer considered for alerts (already filtered for reputation).
     * @param thresholdPercent minimum drop, compared with the previous best, to alert on.
     */
    fun analyze(
        tracker: PriceTrackerEntity,
        best: PriceOfferEntity?,
        offers: List<PriceOfferEntity>,
        thresholdPercent: Int,
    ): List<DealEvent> {
        if (best == null) return emptyList()
        // Already alerted at (about) this price or lower: nothing here is news.
        val lastNotified = tracker.lastNotifiedPrice
        if (lastNotified != null && best.price >= lastNotified * 0.995) return emptyList()
        val events = mutableListOf<DealEvent>()

        tracker.targetPrice?.let { target ->
            if (best.price <= target) events += DealEvent.BelowTarget(best, target)
        }
        val previous = tracker.lastBestPrice
        if (tracker.notifyOnAnyDrop && previous != null && best.price < previous) {
            val percent = percentOff(best.price, previous) ?: 0
            if (percent >= thresholdPercent) events += DealEvent.PriceDrop(best, previous, percent)
        }
        val low = tracker.lowestEverPrice
        if (low != null && best.price < low * 0.99) events += DealEvent.NewLow(best, low)
        if (tracker.notifyOnSale) {
            offers.filter { it.reputable }
                .mapNotNull { o -> o.discountPercent?.takeIf { it >= thresholdPercent }?.let { o to it } }
                .minByOrNull { it.first.price }
                ?.let { (o, pct) -> events += DealEvent.OnSale(o, pct) }
        }
        return events
    }

    /**
     * The price to remember as already alerted once a check finds [bestPrice]. When the price has climbed back up
     * by at least the sale threshold, the old alert is forgotten, so the next sale or drop is news again.
     */
    fun notifiedPriceAfterCheck(lastNotified: Double?, bestPrice: Double?, thresholdPercent: Int): Double? {
        if (lastNotified == null || bestPrice == null) return lastNotified
        return if (bestPrice >= lastNotified * (1 + thresholdPercent.coerceAtLeast(1) / 100.0)) null else lastNotified
    }

    /** The one event worth a notification, by importance, among the kinds the user has switched on. */
    fun pick(events: List<DealEvent>, notifySales: Boolean, notifyPriceDrops: Boolean): DealEvent? =
        events
            .filter { if (it is DealEvent.OnSale) notifySales else notifyPriceDrops }
            .minByOrNull { priority(it) }

    private fun priority(e: DealEvent) = when (e) {
        is DealEvent.BelowTarget -> 0
        is DealEvent.OnSale -> 1
        is DealEvent.PriceDrop -> 2
        is DealEvent.NewLow -> 3
    }

    fun headline(event: DealEvent, name: String, currency: String): Pair<String, String> {
        val price = Money.format(event.offer.price, currency)
        val where = (event.offer.seller ?: event.offer.sourceName) + if (event.offer.isPreOwned) ", pre-owned" else ""
        return when (event) {
            is DealEvent.BelowTarget -> "Target hit: $name" to "$price at $where (target ${Money.format(event.target, currency)})"
            is DealEvent.PriceDrop -> "Price drop −${event.percent}%: $name" to "Now $price at $where, was ${Money.format(event.previous, currency)}"
            is DealEvent.OnSale -> "On sale −${event.percent}%: $name" to "$price at $where (was ${Money.format(event.offer.originalPrice ?: event.offer.price, currency)})"
            is DealEvent.NewLow -> "Lowest price yet: $name" to "$price at $where (previous low ${Money.format(event.previousLow, currency)})"
        }
    }
}

object Money {
    fun format(amount: Double, currency: String): String {
        val format = java.text.NumberFormat.getCurrencyInstance(java.util.Locale.US)
        runCatching { format.currency = java.util.Currency.getInstance(currency) }
        format.maximumFractionDigits = if (amount >= 1000) 0 else 2
        format.minimumFractionDigits = 0
        return format.format(amount)
    }

    fun compact(amount: Double, currency: String): String {
        val symbol = runCatching { java.util.Currency.getInstance(currency).getSymbol(java.util.Locale.US) }.getOrDefault("$")
        return when {
            amount >= 1_000_000 -> "$symbol${"%.1f".format(java.util.Locale.US, amount / 1_000_000)}M"
            amount >= 100_000 -> "$symbol${"%.0f".format(java.util.Locale.US, amount / 1000)}k"
            amount >= 1_000 -> "$symbol${"%.1f".format(java.util.Locale.US, amount / 1000).removeSuffix(".0")}k"
            else -> "$symbol${"%.0f".format(java.util.Locale.US, amount)}"
        }
    }
}
