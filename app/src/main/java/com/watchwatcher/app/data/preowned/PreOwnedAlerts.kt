package com.watchwatcher.app.data.preowned

import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.settings.SettingsRepository

/**
 * Tells the user when a watch on their Wanted list turns up in Analog:Shift's stock. Pre-owned pieces
 * are one of a kind, so each listing is announced once, however long it stays in the shop.
 */
class PreOwnedAlerts(
    private val settings: SettingsRepository,
    private val items: suspend () -> List<CollectionItemEntity>,
    private val stock: suspend () -> PreOwnedStock,
    /** Shows the listings, with their currency. Returns whether the notification was really shown. */
    private val show: (List<PreOwnedWatch>, String) -> Boolean,
) {
    /** Throws when the stock can't be read, so the caller can try again later. */
    suspend fun check() {
        val s = settings.current()
        if (!s.notifyPreOwned || !Shops.isTrusted(Shops.ANALOG_SHIFT, s.trustedSellers)) return
        val wanted = items().filter { it.status == OwnershipStatus.WISHLIST }
        if (wanted.isEmpty()) return
        val stock = stock()
        // An empty answer says more about the site than about the shop. Forgetting what was announced
        // because of it would announce everything again next time.
        if (stock.watches.isEmpty()) return
        val matches = wantedIn(stock.watches, wanted.map { Wish(it.brand, it.model, it.reference) })
        val fresh = settings.newPreOwnedNotices(matches.mapTo(HashSet()) { it.id })
        val shown = fresh.isNotEmpty() && show(matches.filter { it.id in fresh }, stock.currency)
        settings.recordPreOwnedNotices(inStock = stock.watches.mapTo(HashSet()) { it.id }, announced = if (shown) fresh else emptySet())
    }

    /** A watch the user wants, as far as recognising it in a shop goes. */
    data class Wish(val brand: String, val model: String, val reference: String)

    companion object {
        /** The watches in [stock] that are on the Wanted list, in the stock's order. */
        fun wantedIn(stock: List<PreOwnedWatch>, wishes: List<Wish>): List<PreOwnedWatch> {
            if (wishes.isEmpty()) return emptyList()
            val byBrand = wishes.groupBy { SearchNormalizer.normalize(it.brand) }
            return stock.filter { w ->
                byBrand[SearchNormalizer.normalize(w.brand)].orEmpty().any { PreOwnedStore.isSameWatch(w, it.brand, it.model, it.reference) }
            }
        }
    }
}
