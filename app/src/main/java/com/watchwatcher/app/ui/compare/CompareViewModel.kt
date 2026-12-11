package com.watchwatcher.app.ui.compare

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

data class CompareUiState(
    val loading: Boolean = true,
    val left: CompareWatch? = null,
    val right: CompareWatch? = null,
    val rows: List<CompareRow> = emptyList(),
)

/** A watch the picker offers. */
data class PickOption(val key: String, val brand: String, val name: String, val reference: String, val imageUrl: String?, val note: String?)

data class PickerState(val query: String = "", val options: List<PickOption> = emptyList())

private data class Picking(
    val query: String,
    val items: List<com.watchwatcher.app.data.db.CollectionItemEntity>,
    val images: Map<String, String>,
    val chosen: Set<String>,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class CompareViewModel(private val c: AppContainer, first: String, second: String) : ViewModel() {
    private val keys = MutableStateFlow(first to second)
    private val query = MutableStateFlow("")

    /**
     * What the search box shows. It's Compose state, set straight from the keyboard, so the box never
     * waits for the (debounced) search: a box that showed the search's copy of the text dropped
     * letters and jumped the cursor while typing.
     */
    var queryText by mutableStateOf("")
        private set

    val state: StateFlow<CompareUiState> = combine(keys, c.settings.settings) { k, s -> k to s.currency }
        .mapLatest { (k, currency) ->
            val left = resolve(k.first)
            val right = resolve(k.second)
            val rows = if (left != null && right != null) Comparison.rows(left, right, currency) else emptyList()
            CompareUiState(false, left, right, rows)
        }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CompareUiState())

    val picker: StateFlow<PickerState> = combine(query.debounce { if (it.isBlank()) 0L else 150L }, c.collection.items, c.catalog.linkedPictures, keys) { q, items, images, k ->
        Picking(q, items, images, setOf(k.first, k.second))
    }
        .mapLatest { (q, items, images, chosen) ->
            val mine = items.filter { it.status != OwnershipStatus.SOLD }
                .sortedWith(compareBy({ it.status.ordinal }, { it.brand.lowercase() }, { it.model.lowercase() }))
                .map { PickOption(CompareWatch.itemKey(it.id), it.brand, it.displayName, it.reference, it.imageUri ?: it.catalogId?.let(images::get), noteFor(it.status)) }
                .filter { it.key !in chosen }
            if (q.isBlank()) return@mapLatest PickerState(q, mine)
            val words = q.lowercase().split(' ').filter { it.isNotBlank() }
            val myMatches = mine.filter { o -> words.all { w -> "${o.name} ${o.reference}".lowercase().contains(w) } }
            val found = c.catalog.search(q, limit = 40)
                .map { PickOption(CompareWatch.catalogKey(it.id), it.brand, it.displayName, it.reference, it.imageUrl, null) }
                .filter { it.key !in chosen }
            PickerState(q, myMatches + found)
        }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickerState())

    fun setQuery(q: String) {
        queryText = q
        query.value = q
    }

    fun pick(side: Int, key: String) {
        keys.value = if (side == 0) key to keys.value.second else keys.value.first to key
        setQuery("")
    }

    fun swap() { keys.value = keys.value.second to keys.value.first }

    private suspend fun resolve(key: String): CompareWatch? {
        val kind = key.substringBefore(':', "")
        val id = key.substringAfter(':', "")
        val prices = c.database.priceDao()
        return when (kind) {
            "item" -> {
                val item = id.toLongOrNull()?.let { c.collection.get(it) } ?: return null
                val catalog = item.catalogId?.let { c.catalog.get(it) }
                val tracker = prices.trackerForItem(item.id) ?: item.catalogId?.let { prices.trackerForCatalog(it) }
                CompareWatch.of(item, catalog)?.withPrice(tracker)
            }
            "catalog" -> {
                val catalog = c.catalog.get(id) ?: return null
                CompareWatch.of(null, catalog)?.withPrice(prices.trackerForCatalog(id))
            }
            else -> null
        }
    }

    private fun CompareWatch.withPrice(t: PriceTrackerEntity?) =
        if (t?.lastBestPrice == null) this else copy(bestPrice = t.lastBestPrice, bestPriceCurrency = t.currency, bestPriceSeller = t.lastBestSource)

    private fun noteFor(s: OwnershipStatus) = when (s) {
        OwnershipStatus.OWNED -> "In your collection"
        OwnershipStatus.WISHLIST -> "Wanted"
        else -> null
    }
}
