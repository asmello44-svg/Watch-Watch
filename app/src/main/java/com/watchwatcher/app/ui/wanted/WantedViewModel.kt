package com.watchwatcher.app.ui.wanted

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.price.PriceRepository
import com.watchwatcher.app.data.price.QuickLink
import com.watchwatcher.app.di.AppContainer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

enum class WantedSort(val label: String) {
    RECENT("Recently added"),
    CLOSEST("Closest to target"),
    PRICE("Lowest price"),
    BRAND("Brand"),
}

/** A watch on the Wanted list with what the price tracker knows about it. */
data class WantedEntry(
    val item: CollectionItemEntity,
    val tracker: PriceTrackerEntity?,
    val bestOffer: PriceOfferEntity?,
    val imageUrl: String?,
    /** Where to buy: the preferred dealer, or else the first shop listed. */
    val shop: QuickLink?,
) {
    val bestPrice: Double? get() = bestOffer?.price ?: tracker?.lastBestPrice
    val target: Double? get() = tracker?.targetPrice
    val onSale: Boolean get() = (bestOffer?.discountPercent ?: 0) > 0
    val atTarget: Boolean get() = target != null && bestPrice != null && bestPrice!! <= target!!
    val isDeal: Boolean get() = onSale || atTarget

    /** How close the best price is to the target, 0..1 (1 = at or below target). */
    val progressToTarget: Float?
        get() {
            val t = target ?: return null
            val p = bestPrice ?: return null
            return (t / p).toFloat().coerceIn(0f, 1f)
        }
}

data class WantedUiState(
    val loading: Boolean = true,
    val entries: List<WantedEntry> = emptyList(),
    val sort: WantedSort = WantedSort.RECENT,
    val currency: String = "USD",
    val refreshing: Boolean = false,
) {
    val deals: Int get() = entries.count { it.isDeal }
    val totalBest: Double get() = entries.sumOf { it.bestPrice ?: 0.0 }
    val priced: Int get() = entries.count { it.bestPrice != null }
}

sealed interface WantedEvent {
    data class Message(val text: String) : WantedEvent
    data class Bought(val itemId: Long) : WantedEvent
}

class WantedViewModel(private val c: AppContainer) : ViewModel() {
    private val sort = MutableStateFlow(WantedSort.RECENT)
    private val refreshing = MutableStateFlow(false)
    private val _events = MutableSharedFlow<WantedEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<WantedEvent> = _events

    val state: StateFlow<WantedUiState> = combine(
        c.collection.items,
        c.prices.trackers,
        c.prices.allOffers,
        c.catalog.linkedPictures,
        combine(c.settings.settings, sort, refreshing, ::Triple),
    ) { items, trackers, offers, images, (settings, s, r) ->
        val offersBy = offers.filter { it.reputable }.groupBy { it.trackerId }
        val entries = items.filter { it.status == OwnershipStatus.WISHLIST }.map { item ->
            val tracker = trackers.firstOrNull { it.collectionItemId == item.id }
                ?: item.catalogId?.let { id -> trackers.firstOrNull { it.catalogId == id } }
            val best = tracker?.let { offersBy[it.id] }?.minByOrNull { it.price }
            val links = PriceRepository.shopLinks(item.brand, item.model, item.reference, settings.trustedSellers, settings.dealer)
            WantedEntry(
                item = item,
                tracker = tracker,
                bestOffer = best,
                imageUrl = item.imageUri ?: item.catalogId?.let { images[it] } ?: best?.imageUrl,
                shop = links.firstOrNull { it.preferred } ?: links.firstOrNull(),
            )
        }
        val sorted = when (s) {
            WantedSort.RECENT -> entries.sortedByDescending { it.item.addedAt }
            WantedSort.CLOSEST -> entries.sortedWith(compareByDescending<WantedEntry> { it.isDeal }.thenByDescending { it.progressToTarget ?: -1f })
            WantedSort.PRICE -> entries.sortedBy { it.bestPrice ?: Double.MAX_VALUE }
            WantedSort.BRAND -> entries.sortedWith(compareBy({ it.item.brand.lowercase() }, { it.item.model.lowercase() }))
        }
        WantedUiState(false, sorted, s, settings.currency, r)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WantedUiState())

    fun setSort(s: WantedSort) { sort.value = s }

    fun refreshAll() = viewModelScope.launch {
        if (refreshing.value) return@launch
        refreshing.value = true
        try {
            // One watch that can't be tracked or checked doesn't stop the rest, and the spinner
            // always stops.
            state.value.entries.forEach { e ->
                ensureActive() // runCatching would also swallow the cancellation of a cleared screen
                runCatching { c.prices.refresh(e.tracker?.id ?: c.prices.trackWanted(e.item)) }
            }
        } finally {
            refreshing.value = false
        }
        _events.emit(WantedEvent.Message("Checked prices for ${state.value.entries.size} wanted watches"))
    }

    fun track(entry: WantedEntry) = viewModelScope.launch {
        c.trackWanted(entry.item.id)
        _events.emit(WantedEvent.Message("Tracking prices for ${entry.item.brand} ${entry.item.model}"))
    }

    /** Checks the shops for this watch right away (long-press "Check price now"). */
    fun checkNow(entry: WantedEntry) = viewModelScope.launch {
        val id = entry.tracker?.id ?: c.prices.trackWanted(entry.item)
        _events.emit(WantedEvent.Message("Checking prices for ${entry.item.brand} ${entry.item.model}…"))
        runCatching { c.prices.refresh(id) }
            .onFailure { _events.emit(WantedEvent.Message("Couldn't check prices right now. Try again later.")) }
    }

    fun markBought(entry: WantedEntry) = viewModelScope.launch {
        val id = c.collection.markBought(entry.item.id, entry.bestPrice, entry.bestOffer?.seller ?: entry.tracker?.lastBestSource)
        _events.emit(WantedEvent.Bought(id))
    }

    fun remove(entry: WantedEntry) = viewModelScope.launch {
        c.collection.delete(entry.item)
        _events.emit(WantedEvent.Message("Removed ${entry.item.brand} ${entry.item.model} from Wanted"))
    }
}
