package com.watchwatch.app.data.price

import com.watchwatch.app.data.catalog.SearchNormalizer
import com.watchwatch.app.data.specs.Manufacturers

/**
 * Decides whether an offer comes from a reputable source. The list is editable in Settings;
 * these defaults are established authorized dealers, large grey-market retailers with
 * authenticity guarantees, and pre-owned specialists.
 */
object ReputableSellers {

    val DEFAULT: Set<String> = setOf(
        "Chrono24",
        "Jomashop",
        "Bob's Watches",
        "Crown & Caliber",
        "The 1916 Company",
        "WatchBox",
        "Watchfinder",
        "Chronext",
        "Bezel",
        "Hodinkee",
        "Tourneau",
        "Bucherer",
        "Mayors",
        "Watches of Switzerland",
        "Goldsmiths",
        "Ernest Jones",
        "Beaverbrooks",
        "Ben Bridge",
        "Topper",
        "Long's Jewelers",
        "Govberg",
        "SwissWatchExpo",
        "DavidSW",
        "Ashford",
        "Nordstrom",
        "Macy's",
        "Bloomingdale's",
        "Saks Fifth Avenue",
        "Neiman Marcus",
        "Amazon.com",
        "Seiko Boutique",
        "Grand Seiko Boutique",
        "eBay Authenticity Guarantee",
    )

    data class Verdict(val reputable: Boolean, val note: String?)

    fun evaluate(offer: FoundOffer, trusted: Set<String>): Verdict {
        if (offer.trustedBySource) return Verdict(true, offer.trustNote)
        val seller = offer.seller ?: offer.sourceName
        val s = SearchNormalizer.compact(seller)
        trusted.firstOrNull { t -> val key = SearchNormalizer.compact(t); key.isNotEmpty() && (s == key || s.contains(key)) }
            ?.let { return Verdict(true, "Trusted seller: $it") }
        // The brand's own boutique / official store.
        Manufacturers.all.firstOrNull { m ->
            val brandKey = SearchNormalizer.compact(m.brand)
            brandKey.length >= 4 && (s == brandKey || s == brandKey + "official" || s.startsWith(brandKey + "boutique") || offer.url.contains(m.domain.removePrefix("www.")))
        }?.let { return Verdict(true, "Official ${it.brand} store") }
        return Verdict(false, offer.trustNote)
    }
}
