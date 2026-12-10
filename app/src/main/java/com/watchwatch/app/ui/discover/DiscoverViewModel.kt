package com.watchwatch.app.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatch.app.data.catalog.CatalogFilters
import com.watchwatch.app.data.db.CatalogWatchEntity
import com.watchwatch.app.data.encyclopedia.EncyclopediaHit
import com.watchwatch.app.di.AppContainer
import com.watchwatch.app.ui.detail.Section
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
    val results: List<CatalogWatchEntity> = emptyList(),
    val searching: Boolean = false,
    val web: Section<List<EncyclopediaHit>> = Section.Idle,
    val syncing: Boolean = false,
)

data class DiscoverUiState(
    val search: SearchState = SearchState(),
    val brands: List<String> = emptyList(),
    val recent: List<CatalogWatchEntity> = emptyList(),
    val catalogCount: Int = 0,
    val lastSync: Long = 0,
    val catalogUrl: String = "",
) {
    val browsing: Boolean get() = search.query.isBlank() && search.brand == null && search.movementType == null
}

sealed interface DiscoverEvent {
    data class Message(val text: String) : DiscoverEvent
    data class OpenTracker(val id: Long) : DiscoverEvent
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
        c.catalog.recentlyUpdated(12),
        c.catalog.count,
        c.settings.settings,
    ) { s, brands, recent, count, settings ->
        DiscoverUiState(s, brands, recent, count, settings.lastCatalogSync, settings.catalogUrl)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiscoverUiState(search = SearchState(query = initialQuery)))

    init {
        viewModelScope.launch {
            combine(search, c.catalog.count) { s, _ -> Triple(s.query, s.brand, s.movementType) }
                .distinctUntilChanged()
                .debounce(180)
                .collect { (q, brand, movement) -> runSearch(q, brand, movement) }
        }
    }

    private suspend fun runSearch(query: String, brand: String?, movement: String?) {
        if (query.isBlank() && brand == null && movement == null) {
            search.update { it.copy(results = emptyList(), searching = false, web = Section.Idle) }
            return
        }
        search.update { it.copy(searching = true) }
        val results = c.catalog.search(query, CatalogFilters(brand = brand, movementType = movement), limit = 120)
        search.update { it.copy(results = results, searching = false) }
        if (query.length >= 3 && results.size < 6) searchWeb(query) else search.update { it.copy(web = Section.Idle) }
    }

    private fun searchWeb(query: String) {
        webJob?.cancel()
        webJob = viewModelScope.launch {
            search.update { it.copy(web = Section.Loading) }
            val hits = runCatching { c.encyclopedia.search("$query watch", 6) }
            search.update { s ->
                if (s.query != query) s else s.copy(web = hits.fold({ Section.Ready(it) }, { Section.Failed(it.message ?: "Offline") }))
            }
        }
    }

    fun setQuery(q: String) = search.update { it.copy(query = q) }
    fun setBrand(b: String?) = search.update { it.copy(brand = b) }
    fun setMovement(m: String?) = search.update { it.copy(movementType = m) }

    fun syncCatalog() = viewModelScope.launch {
        search.update { it.copy(syncing = true) }
        val result = runCatching { c.catalog.syncRemote() }
        search.update { it.copy(syncing = false) }
        _events.emit(
            DiscoverEvent.Message(
                result.fold(
                    { r -> if (r.added + r.updated == 0) "Your watch database is up to date" else "Database updated: ${r.added} new, ${r.updated} updated" },
                    { e -> "Couldn't update the database (${e.message ?: "network error"})" },
                ),
            ),
        )
    }

    fun track(watch: CatalogWatchEntity) = viewModelScope.launch {
        val id = c.prices.createTracker(watch.brand, watch.model, watch.reference, catalogId = watch.id)
        _events.emit(DiscoverEvent.OpenTracker(id))
        runCatching { c.prices.refresh(id) }
    }
}
