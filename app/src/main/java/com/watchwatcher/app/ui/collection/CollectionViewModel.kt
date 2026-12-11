package com.watchwatcher.app.ui.collection

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatcher.app.data.collection.CollectionStats
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class CollectionSort(val label: String) {
    RECENT("Recently added"),
    BRAND("Brand"),
    VALUE("Value"),
    MOST_WORN("Most worn"),
}

data class CollectionUiState(
    val loading: Boolean = true,
    val filter: OwnershipStatus = OwnershipStatus.OWNED,
    val sort: CollectionSort = CollectionSort.RECENT,
    val items: List<CollectionItemEntity> = emptyList(),
    val stats: CollectionStats = CollectionStats(),
    val currency: String = "USD",
    /** Pictures from the watch database (brand websites), by catalog id, for watches without the user's own photo. */
    val catalogImages: Map<String, String> = emptyMap(),
) {
    fun imageFor(item: CollectionItemEntity): String? = item.imageUri ?: item.catalogId?.let(catalogImages::get)
}

class CollectionViewModel(private val c: AppContainer) : ViewModel() {
    private val filter = MutableStateFlow(OwnershipStatus.OWNED)
    private val sort = MutableStateFlow(CollectionSort.RECENT)

    private val catalogImages = c.catalog.linkedPictures

    val state: StateFlow<CollectionUiState> = combine(c.collection.snapshot, filter, sort, c.settings.settings, catalogImages) { snap, f, s, settings, images ->
        val filtered = snap.items.filter { it.status == f }
        val sorted = when (s) {
            CollectionSort.RECENT -> filtered.sortedByDescending { it.addedAt }
            CollectionSort.BRAND -> filtered.sortedWith(compareBy({ it.brand.lowercase() }, { it.model.lowercase() }))
            CollectionSort.VALUE -> filtered.sortedByDescending { it.estimatedValue ?: it.purchasePrice ?: 0.0 }
            CollectionSort.MOST_WORN -> filtered.sortedByDescending { snap.stats.wearCounts[it.id] ?: 0 }
        }
        CollectionUiState(false, f, s, sorted, snap.stats, settings.currency, images)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CollectionUiState())

    fun setFilter(status: OwnershipStatus) { filter.value = status }
    fun setSort(s: CollectionSort) { sort.value = s }
    fun toggleWorn(itemId: Long) = viewModelScope.launch { c.collection.toggleWornToday(itemId) }

    /** Moves a watch between owned and sold (a long-press shortcut; the watch keeps all its details). */
    fun setStatus(item: CollectionItemEntity, status: OwnershipStatus) = viewModelScope.launch {
        c.collection.get(item.id)?.let { c.collection.save(it.copy(status = status)) }
    }
}
