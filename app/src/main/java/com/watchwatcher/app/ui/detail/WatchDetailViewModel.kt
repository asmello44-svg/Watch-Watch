package com.watchwatcher.app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatcher.app.data.catalog.CatalogWatchDto
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PricePointEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.db.WearEntity
import com.watchwatcher.app.data.encyclopedia.EncyclopediaSummary
import com.watchwatcher.app.data.reviews.Review
import com.watchwatcher.app.data.specs.SpecsLookupResult
import com.watchwatcher.app.data.video.Video
import com.watchwatcher.app.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface Section<out T> {
    data object Idle : Section<Nothing>
    data object Loading : Section<Nothing>
    data class Ready<T>(val data: T) : Section<T>
    data class Failed(val message: String) : Section<Nothing>
}

sealed interface SpecsRefresh {
    data object Idle : SpecsRefresh
    data object Loading : SpecsRefresh
    data class Done(val pageUrl: String, val fieldsFound: Int) : SpecsRefresh
    data class NotFound(val reason: String, val manualSearchUrl: String?) : SpecsRefresh
}

data class OnlineState(
    val overview: Section<List<EncyclopediaSummary>> = Section.Idle,
    val reviews: Section<List<Review>> = Section.Idle,
    val videos: Section<List<Video>> = Section.Idle,
    val specs: SpecsRefresh = SpecsRefresh.Idle,
    val pricesRefreshing: Boolean = false,
)

data class DetailUiState(
    val loaded: Boolean = false,
    val catalog: CatalogWatchEntity? = null,
    val item: CollectionItemEntity? = null,
    val ownedCopies: List<CollectionItemEntity> = emptyList(),
    val tracker: PriceTrackerEntity? = null,
    val offers: List<PriceOfferEntity> = emptyList(),
    val history: List<PricePointEntity> = emptyList(),
    val wears: List<WearEntity> = emptyList(),
    val currency: String = "USD",
    val hasYoutubeKey: Boolean = false,
    val online: OnlineState = OnlineState(),
) {
    val brand: String get() = catalog?.brand ?: item?.brand.orEmpty()
    val model: String get() = catalog?.model ?: item?.model.orEmpty()
    val reference: String get() = catalog?.reference?.takeIf { it.isNotBlank() } ?: item?.reference.orEmpty()
    val family: String? get() = catalog?.family
    val imageUrl: String? get() = item?.imageUri ?: catalog?.imageUrl
    val wornToday: Boolean get() = wears.any { it.day == com.watchwatcher.app.data.collection.CollectionRepository.today() }
}

sealed interface DetailEvent {
    data class Message(val text: String) : DetailEvent
    data class AddedToCollection(val itemId: Long, val status: OwnershipStatus) : DetailEvent
    data class OpenTracker(val trackerId: Long) : DetailEvent
    data object Deleted : DetailEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class WatchDetailViewModel(
    private val c: AppContainer,
    catalogId: String?,
    private val itemId: Long,
) : ViewModel() {

    private val online = MutableStateFlow(OnlineState())
    private val _events = MutableSharedFlow<DetailEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<DetailEvent> = _events

    private val itemFlow: Flow<CollectionItemEntity?> = if (itemId > 0) c.collection.observe(itemId) else flowOf(null)
    private val catalogIdFlow: Flow<String?> = itemFlow.map { it?.catalogId ?: catalogId }
    private val catalogFlow: Flow<CatalogWatchEntity?> = catalogIdFlow.flatMapLatest { id -> if (id != null) c.catalog.observe(id) else flowOf(null) }
    private val trackerFlow: Flow<PriceTrackerEntity?> = combine(itemFlow, catalogIdFlow) { i, cid -> i to cid }.flatMapLatest { (i, cid) ->
        when {
            i != null -> c.prices.trackerForItem(i.id).flatMapLatest { t -> if (t != null || cid == null) flowOf(t) else c.prices.trackerForCatalog(cid) }
            cid != null -> c.prices.trackerForCatalog(cid)
            else -> flowOf(null)
        }
    }
    private val offersFlow = trackerFlow.flatMapLatest { t -> if (t != null) c.prices.offers(t.id) else flowOf(emptyList()) }
    private val historyFlow = trackerFlow.flatMapLatest { t -> if (t != null) c.prices.history(t.id) else flowOf(emptyList()) }
    private val wearsFlow = if (itemId > 0) c.collection.wearsFor(itemId) else flowOf(emptyList())
    private val copiesFlow = catalogIdFlow.flatMapLatest { id -> if (id != null) c.collection.observeByCatalog(id) else flowOf(emptyList()) }

    val state: StateFlow<DetailUiState> = combine(
        combine(itemFlow, catalogFlow, trackerFlow, ::Triple),
        combine(offersFlow, historyFlow, wearsFlow, ::Triple),
        copiesFlow,
        c.settings.settings,
        online,
    ) { (item, catalog, tracker), (offers, history, wears), copies, settings, onlineState ->
        DetailUiState(
            loaded = true,
            catalog = catalog,
            item = item,
            ownedCopies = copies,
            tracker = tracker,
            offers = offers,
            history = history,
            wears = wears,
            currency = settings.currency,
            hasYoutubeKey = settings.hasYoutube,
            online = onlineState,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailUiState())

    init {
        viewModelScope.launch {
            // Load the overview once we know what watch this is.
            val s = state.filterNotNullLoaded()
            if (s.brand.isNotBlank()) loadOverview(s)
            // No picture yet: fetch one from the brand's website (unless the user has their own photo).
            if (s.item?.imageUri == null && s.catalog?.imageUrl.isNullOrBlank()) c.lookUpPicture(s.catalog?.id)
        }
    }

    private suspend fun StateFlow<DetailUiState>.filterNotNullLoaded(): DetailUiState =
        map { it.takeIf { s -> s.loaded && (s.catalog != null || s.item != null) } }.filterNotNull().first()

    private fun loadOverview(s: DetailUiState) = viewModelScope.launch {
        online.update { it.copy(overview = Section.Loading) }
        val result = runCatching { c.encyclopedia.overviewFor(s.brand, s.family, s.model) }
        online.update { it.copy(overview = result.fold({ Section.Ready(it) }, { Section.Failed(it.message ?: "Couldn't reach Wikipedia") })) }
    }

    fun loadReviews(force: Boolean = false) {
        if (!force && online.value.reviews !is Section.Idle) return
        viewModelScope.launch {
            val s = state.filterNotNullLoaded()
            online.update { it.copy(reviews = Section.Loading) }
            val result = runCatching { c.reviews.reviewsFor(s.brand, s.model, s.reference) }
            online.update { it.copy(reviews = result.fold({ Section.Ready(it) }, { Section.Failed(it.message ?: "Couldn't load reviews") })) }
        }
    }

    fun loadVideos(force: Boolean = false) {
        if (!force && online.value.videos !is Section.Idle) return
        viewModelScope.launch {
            val s = state.filterNotNullLoaded()
            val key = c.settings.current().youtubeApiKey
            if (key.isBlank()) {
                online.update { it.copy(videos = Section.Ready(emptyList())) }
                return@launch
            }
            online.update { it.copy(videos = Section.Loading) }
            val result = runCatching { c.videos.search(s.brand, s.model, s.reference, key) }
            online.update { it.copy(videos = result.fold({ Section.Ready(it) }, { Section.Failed(it.message ?: "Couldn't load videos") })) }
        }
    }

    fun refreshSpecs() = viewModelScope.launch {
        val s = state.value
        val catalog = s.catalog ?: ensureCatalogEntry(s) ?: return@launch
        online.update { it.copy(specs = SpecsRefresh.Loading) }
        val result = runCatching { c.specs.refresh(catalog) }.getOrElse {
            SpecsLookupResult.NotFound(it.message ?: "Network error", c.specs.manualSearchUrl(catalog))
        }
        online.update {
            it.copy(
                specs = when (result) {
                    is SpecsLookupResult.Found -> SpecsRefresh.Done(result.pageUrl, result.product.specs.size)
                    is SpecsLookupResult.NotFound -> SpecsRefresh.NotFound(result.reason, result.manualSearchUrl)
                },
            )
        }
    }

    /** Imports specs from a manufacturer page URL the user pasted. */
    fun importSpecsFrom(url: String) = viewModelScope.launch {
        val s = state.value
        val catalog = s.catalog ?: ensureCatalogEntry(s) ?: return@launch
        online.update { it.copy(specs = SpecsRefresh.Loading) }
        val outcome = runCatching {
            val product = c.specs.fetchProduct(url.trim())
            c.catalog.applyManufacturerData(catalog.id, product, url.trim())
            product
        }
        online.update {
            it.copy(
                specs = outcome.fold(
                    { p -> SpecsRefresh.Done(url, p.specs.size) },
                    { e -> SpecsRefresh.NotFound(e.message ?: "Couldn't read that page", null) },
                ),
            )
        }
    }

    /** Custom collection items get a catalog entry so manufacturer data has somewhere to live. */
    private suspend fun ensureCatalogEntry(s: DetailUiState): CatalogWatchEntity? {
        val item = s.item ?: return null
        val id = c.catalog.addCustom(CatalogWatchDto(brand = item.brand, model = item.model, reference = item.reference, imageUrl = item.imageUri?.takeIf { it.startsWith("http") }))
        c.collection.save(item.copy(catalogId = id))
        return c.catalog.get(id)
    }

    fun addToCollection(status: OwnershipStatus) = viewModelScope.launch {
        val catalog = state.value.catalog ?: return@launch
        val id = c.collection.addFromCatalog(catalog, status)
        if (status == OwnershipStatus.WISHLIST) c.trackWanted(id)
        _events.emit(DetailEvent.AddedToCollection(id, status))
    }

    fun trackPrice() = viewModelScope.launch {
        val s = state.value
        s.tracker?.let { _events.emit(DetailEvent.OpenTracker(it.id)); return@launch }
        val id = c.prices.createTracker(
            brand = s.brand,
            model = s.model,
            reference = s.reference,
            catalogId = s.catalog?.id,
            collectionItemId = s.item?.id,
        )
        _events.emit(DetailEvent.Message("Tracking prices for ${s.brand} ${s.model}"))
        refreshPrices(id)
    }

    fun refreshPrices(trackerId: Long? = null) = viewModelScope.launch {
        val id = trackerId ?: state.value.tracker?.id ?: return@launch
        online.update { it.copy(pricesRefreshing = true) }
        val outcome = runCatching { c.prices.refresh(id) }
        online.update { it.copy(pricesRefreshing = false) }
        outcome.exceptionOrNull()?.let { _events.emit(DetailEvent.Message(it.message ?: "Price check failed")) }
    }

    fun toggleWorn() = viewModelScope.launch {
        if (itemId > 0) {
            val worn = c.collection.toggleWornToday(itemId)
            _events.emit(DetailEvent.Message(if (worn) "Logged today's wrist time" else "Removed today's wear"))
        }
    }

    fun setStatus(status: OwnershipStatus) = viewModelScope.launch {
        state.value.item?.let { c.collection.save(it.copy(status = status)) }
    }

    fun delete() = viewModelScope.launch {
        state.value.item?.let {
            c.collection.delete(it)
            _events.emit(DetailEvent.Deleted)
        }
    }
}
