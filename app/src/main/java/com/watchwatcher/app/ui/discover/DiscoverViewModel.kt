package com.watchwatcher.app.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatcher.app.data.catalog.CatalogFilters
import com.watchwatcher.app.data.catalog.SearchSuggestion
import com.watchwatcher.app.data.catalog.SizeRange
import com.watchwatcher.app.data.catalog.SuggestionKind
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.specs.Manufacturer
import com.watchwatcher.app.data.specs.Manufacturers
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.price.FoundOffer
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.detail.Section
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchState(
    val query: String = "",
    val brand: String? = null,
    val movementType: String? = null,
    val size: SizeRange? = null,
    val material: String? = null,
    val feature: String? = null,
    val suggestions: List<SearchSuggestion> = emptyList(),
    val results: List<CatalogWatchEntity> = emptyList(),
    val searching: Boolean = false,
    /** The search at the user's shops: watches they list, with prices. */
    val web: Section<List<FoundOffer>> = Section.Idle,
    val syncing: Boolean = false,
) {
    val filters: CatalogFilters
        get() = CatalogFilters(brand = brand, movementType = movementType, minDiameter = size?.min, maxDiameter = size?.max, material = material, feature = feature)
    val filtering: Boolean get() = filters != CatalogFilters()
}

data class DiscoverUiState(
    val search: SearchState = SearchState(),
    val brands: List<String> = emptyList(),
    val recent: List<CatalogWatchEntity> = emptyList(),
    val catalogCount: Int = 0,
    val lastSync: Long = 0,
    val catalogUrl: String = "",
    /** Watches the brands released recently, which the app added on its own. Newest first. */
    val releases: List<CatalogWatchEntity> = emptyList(),
    /** Catalog ids of watches in the collection and on the Wanted list, for the long-press menu. */
    val owned: Set<String> = emptySet(),
    val wanted: Set<String> = emptySet(),
) {
    val browsing: Boolean get() = search.query.isBlank() && !search.filtering
    /** The manufacturer the search is about, for searching its official website. */
    val manufacturer: Manufacturer? get() = search.brand?.let(Manufacturers::forBrand) ?: Manufacturers.detect(search.query)
}

sealed interface DiscoverEvent {
    data class Message(val text: String) : DiscoverEvent
    data class OpenTracker(val id: Long) : DiscoverEvent
    data class AddedToWanted(val name: String) : DiscoverEvent
    data class AddedToCollection(val name: String, val itemId: Long) : DiscoverEvent
}

@OptIn(FlowPreview::class)
class DiscoverViewModel(private val c: AppContainer, initialQuery: String) : ViewModel() {

    private val search = MutableStateFlow(SearchState(query = initialQuery))
    private val _events = MutableSharedFlow<DiscoverEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<DiscoverEvent> = _events
    private var webJob: Job? = null

    val state: StateFlow<DiscoverUiState> = combine(
        search,
        c.catalog.brands,
        combine(c.catalog.featured(12), c.catalog.newReleases, c.collection.items) { recent, releases, items -> Triple(recent, releases, items) },
        c.catalog.count,
        c.settings.settings,
    ) { s, brands, (recent, releases, items), count, settings ->
        fun ids(status: OwnershipStatus) = items.filter { it.status == status }.mapNotNullTo(HashSet()) { it.catalogId }
        DiscoverUiState(s, brands, recent, count, settings.lastCatalogSync, settings.catalogUrl, releases, ids(OwnershipStatus.OWNED), ids(OwnershipStatus.WISHLIST))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiscoverUiState(search = SearchState(query = initialQuery)))

    init {
        viewModelScope.launch {
            combine(search, c.catalog.count) { s, _ -> s.query to s.filters }
                .distinctUntilChanged()
                .debounce(180)
                .collect { (q, filters) -> runSearch(q, filters) }
        }
    }

    private suspend fun runSearch(query: String, filters: CatalogFilters) {
        if (query.isBlank() && filters == CatalogFilters()) {
            search.update { it.copy(results = emptyList(), suggestions = emptyList(), searching = false, web = Section.Idle) }
            return
        }
        search.update { it.copy(searching = true) }
        val results = c.catalog.search(query, filters, limit = 120)
        val suggestions = if (query.isBlank()) emptyList() else c.catalog.suggestions(query).filterNot { it.kind == SuggestionKind.BRAND && it.brand == filters.brand }
        search.update { it.copy(results = results, suggestions = suggestions, searching = false) }
        if (query.length >= 3 && results.size < 6) searchWeb(query) else search.update { it.copy(web = Section.Idle) }
    }

    private fun searchWeb(query: String) {
        webJob?.cancel()
        webJob = viewModelScope.launch {
            search.update { it.copy(web = Section.Loading) }
            val hits = runCatching { c.prices.browseShops(query) }
            search.update { s ->
                if (s.query != query) s else s.copy(web = hits.fold({ Section.Ready(it) }, { Section.Failed(it.message ?: "Offline") }))
            }
        }
    }

    fun setQuery(q: String) = search.update { it.copy(query = q) }
    fun setBrand(b: String?) = search.update { it.copy(brand = b) }
    fun setMovement(m: String?) = search.update { it.copy(movementType = m) }
    fun setSize(r: SizeRange?) = search.update { it.copy(size = r) }
    fun setMaterial(m: String?) = search.update { it.copy(material = m) }
    fun setFeature(f: String?) = search.update { it.copy(feature = f) }
    fun clearFilters() = search.update { it.copy(brand = null, movementType = null, size = null, material = null, feature = null) }

    /** Pull-to-refresh on Search: updates the watch database, then looks for new releases. */
    fun refresh() = viewModelScope.launch {
        if (search.value.syncing) return@launch
        search.update { it.copy(syncing = true) }
        val db = runCatching { c.catalog.syncRemote() }
        val releases = runCatching { c.releases.check() }
        search.update { it.copy(syncing = false) }
        val added = releases.getOrNull().orEmpty()
        val message = when {
            added.size == 1 -> "New release: ${added.first().brand} ${added.first().model}"
            added.size > 1 -> "${added.size} new releases added"
            db.isFailure && releases.isFailure -> "Couldn't check for updates. Try again later."
            else -> db.getOrNull()?.takeIf { it.added + it.updated > 0 }?.let { "Database updated: ${it.added} new, ${it.updated} updated" }
                ?: "Your watch database is up to date"
        }
        _events.emit(DiscoverEvent.Message(message))
    }

    fun syncCatalog() = viewModelScope.launch {
        search.update { it.copy(syncing = true) }
        val result = runCatching { c.catalog.syncRemote() }
        search.update { it.copy(syncing = false) }
        _events.emit(
            DiscoverEvent.Message(
                result.fold(
                    { r -> if (r.added + r.updated == 0) "Your watch database is up to date" else "Database updated: ${r.added} new, ${r.updated} updated" },
                    { e -> e.message ?: "Couldn't update the watch database" },
                ),
            ),
        )
    }

    /** Adds a watch to the Wanted list; its price is tracked automatically. */
    fun addToWanted(watch: CatalogWatchEntity) = viewModelScope.launch {
        val id = c.collection.addFromCatalog(watch, OwnershipStatus.WISHLIST)
        c.trackWanted(id) // also fetches the watch's picture
        _events.emit(DiscoverEvent.AddedToWanted("${watch.brand} ${watch.model}"))
    }

    /** Adds a watch the user owns; they can then fill in its serial number, papers and so on. */
    fun addToCollection(watch: CatalogWatchEntity) = viewModelScope.launch {
        val id = c.collection.addFromCatalog(watch, OwnershipStatus.OWNED)
        if (watch.imageUrl.isNullOrBlank()) c.lookUpPicture(watch.id)
        _events.emit(DiscoverEvent.AddedToCollection("${watch.brand} ${watch.model}", id))
    }

    fun track(watch: CatalogWatchEntity) = viewModelScope.launch {
        val id = c.prices.createTracker(watch.brand, watch.model, watch.reference, catalogId = watch.id)
        _events.emit(DiscoverEvent.OpenTracker(id))
        runCatching { c.prices.refresh(id) }
    }
}
