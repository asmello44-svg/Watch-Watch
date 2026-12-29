package com.watchwatcher.app.ui.prices

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatcher.app.data.db.ConditionFilter
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PricePointEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.price.SourceStatus
import com.watchwatcher.app.data.settings.AppSettings
import com.watchwatcher.app.data.price.PriceRepository
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.preferredFirst
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TrackerSummary(
    val tracker: PriceTrackerEntity,
    val bestOffer: PriceOfferEntity?,
    val history: List<PricePointEntity>,
    val imageUrl: String?,
) {
    val changePercent: Double?
        get() {
            if (history.size < 2) return null
            val first = history.first().bestPrice
            val last = history.last().bestPrice
            return (last - first) / first * 100
        }
    val isDeal: Boolean
        get() = (bestOffer?.discountPercent ?: 0) > 0 ||
            (tracker.targetPrice != null && (tracker.lastBestPrice ?: Double.MAX_VALUE) <= tracker.targetPrice)
}

data class PricesUiState(
    val loading: Boolean = true,
    val trackers: List<TrackerSummary> = emptyList(),
    val sources: List<SourceStatus> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val refreshing: Boolean = false,
) {
    val deals: List<TrackerSummary> get() = trackers.filter { it.isDeal }
}

class PricesViewModel(private val c: AppContainer) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val messages: SharedFlow<String> = _messages

    val state: StateFlow<PricesUiState> = combine(
        c.prices.trackers,
        c.prices.allOffers,
        c.prices.allHistory,
        c.catalog.linkedPictures,
        combine(c.settings.settings, refreshing, ::Pair),
    ) { trackers, offers, history, images, (settings, isRefreshing) ->
        val offersBy = offers.groupBy { it.trackerId }
        val historyBy = history.groupBy { it.trackerId }
        PricesUiState(
            loading = false,
            trackers = trackers.map { t ->
                val trackerOffers = offersBy[t.id].orEmpty()
                val best = trackerOffers.filter { it.reputable }.minByOrNull { it.price }
                TrackerSummary(t, best, historyBy[t.id].orEmpty(), t.catalogId?.let { images[it] } ?: best?.imageUrl)
            },
            sources = c.prices.sourceStatuses(settings),
            settings = settings,
            refreshing = isRefreshing,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PricesUiState())

    fun dismissShopsHint() = viewModelScope.launch { c.settings.dismissShopsHint() }

    fun refreshAll() = viewModelScope.launch {
        if (refreshing.value) return@launch
        refreshing.value = true
        val trackers = state.value.trackers.map { it.tracker }.filter { it.enabled }
        val outcomes = trackers.map { t -> async { runCatching { c.prices.refresh(t.id) }.getOrNull() } }.awaitAll()
        refreshing.value = false
        val deals = outcomes.filterNotNull().count { it.events.isNotEmpty() }
        _messages.emit(if (deals > 0) "$deals watches have new deals" else "Prices checked")
    }
}

data class TrackerUiState(
    val loaded: Boolean = false,
    val tracker: PriceTrackerEntity? = null,
    val offers: List<PriceOfferEntity> = emptyList(),
    val history: List<PricePointEntity> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val refreshing: Boolean = false,
)

class TrackerViewModel(private val c: AppContainer, private val trackerId: Long) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val messages: SharedFlow<String> = _messages
    private val _deleted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val deleted: SharedFlow<Unit> = _deleted

    val state: StateFlow<TrackerUiState> = combine(
        c.prices.tracker(trackerId),
        c.prices.offers(trackerId),
        c.prices.history(trackerId),
        c.settings.settings,
        refreshing,
    ) { t, offers, history, settings, r -> TrackerUiState(true, t, offers.preferredFirst(t?.brand.orEmpty(), settings), history, settings, r) }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrackerUiState())

    private fun edit(transform: (PriceTrackerEntity) -> PriceTrackerEntity) = viewModelScope.launch {
        state.value.tracker?.let { c.prices.updateTracker(transform(it)) }
    }

    fun setTarget(price: Double?) = edit { it.copy(targetPrice = price, lastNotifiedPrice = null) }
    fun setNotifyDrops(v: Boolean) = edit { it.copy(notifyOnAnyDrop = v) }
    fun setNotifySales(v: Boolean) = edit { it.copy(notifyOnSale = v) }
    fun setEnabled(v: Boolean) = edit { it.copy(enabled = v) }
    fun setCondition(v: ConditionFilter) = edit { it.copy(condition = v) }
    fun setQuery(q: String) = edit { it.copy(query = q.trim().ifBlank { it.query }) }
    fun addUrl(url: String) {
        val refused = PriceRepository.whyNotTracked(url)
        if (refused != null) _messages.tryEmit(refused)
        else edit { t -> if (url.startsWith("http") && url !in t.trackedUrls) t.copy(trackedUrls = t.trackedUrls + url.trim()) else t }
    }
    fun removeUrl(url: String) = edit { it.copy(trackedUrls = it.trackedUrls - url) }

    fun refresh() = viewModelScope.launch {
        refreshing.value = true
        val outcome = runCatching { c.prices.refresh(trackerId) }
        refreshing.value = false
        outcome.onFailure { _messages.emit(it.message ?: "Price check failed") }
            .onSuccess { o -> _messages.emit(if (o == null) "Tracker not found" else "Found ${o.offers.size} offers") }
    }

    fun delete() = viewModelScope.launch {
        state.value.tracker?.let { c.prices.deleteTracker(it) }
        _deleted.emit(Unit)
    }
}
