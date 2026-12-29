package com.watchwatcher.app.ui.prices

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatcher.app.data.catalog.CatalogWatchDto
import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.preowned.PreOwnedAlerts
import com.watchwatcher.app.data.preowned.PreOwnedStock
import com.watchwatcher.app.data.preowned.PreOwnedWatch
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.data.price.Shop
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.ContentCard
import com.watchwatcher.app.ui.common.DealBadge
import com.watchwatcher.app.ui.common.EmptyState
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.LongPressMenuBox
import com.watchwatcher.app.ui.common.MenuAction
import com.watchwatcher.app.ui.common.MessageCard
import com.watchwatcher.app.ui.common.SearchField
import com.watchwatcher.app.ui.common.WatchArt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The two parts of the Prices tab. */
enum class PricesSection(val label: String, val icon: ImageVector) {
    TRACKING("Tracking", Icons.Outlined.Sell),
    PRE_OWNED("Pre-owned", Icons.Outlined.Storefront),
}

enum class PreOwnedSort(val label: String) { NEWEST("Just in"), SALE("Marked down"), LOW("Lowest price"), HIGH("Highest price") }

data class PreOwnedChoices(
    val sort: PreOwnedSort = PreOwnedSort.NEWEST,
    val brand: String? = null,
    val vintage: Boolean = false,
    val wanted: Boolean = false,
    val query: String = "",
)

data class PreOwnedUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val choices: PreOwnedChoices = PreOwnedChoices(),
    val watches: List<PreOwnedWatch> = emptyList(),
    /** Everything in stock, before filtering. */
    val total: Int = 0,
    val currency: String = "USD",
    val fetchedAt: Long? = null,
    /** Brands in stock with how many of each, most first. */
    val brands: List<Pair<String, Int>> = emptyList(),
    /** Watches in stock that are on the user's Wanted list. */
    val wanted: Set<Long> = emptySet(),
    /** The user's preferred pre-owned dealer, when that isn't the one whose stock is shown here. */
    val first: Shop? = null,
    /** What's on the Wanted list, to look for at [first]. */
    val wishes: List<PreOwnedAlerts.Wish> = emptyList(),
    /** The user's other trusted pre-owned dealers. */
    val dealers: List<Shop> = emptyList(),
    val problem: String? = null,
)

class PreOwnedViewModel(private val c: AppContainer) : ViewModel() {
    private data class Loaded(val stock: PreOwnedStock? = null, val busy: Boolean = false, val problem: String? = null)

    private val loaded = MutableStateFlow(Loaded())
    private val choices = MutableStateFlow(PreOwnedChoices())
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val messages: SharedFlow<String> = _messages

    /** What follows from the stock and the Wanted list. Kept apart from the choices, so typing in the search doesn't work it out again. */
    private data class Facts(val stock: PreOwnedStock?, val brands: List<Pair<String, Int>>, val wanted: Set<Long>, val wishes: List<PreOwnedAlerts.Wish>)

    private val facts = combine(
        loaded.map { it.stock }.distinctUntilChanged(),
        c.collection.items.map { items -> items.filter { it.status == OwnershipStatus.WISHLIST }.map { PreOwnedAlerts.Wish(it.brand, it.model, it.reference) } }.distinctUntilChanged(),
    ) { stock, wishes ->
        val all = stock?.watches.orEmpty()
        Facts(
            stock,
            brands = all.groupingBy { it.brand }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }),
            wanted = PreOwnedAlerts.wantedIn(all, wishes).mapTo(HashSet()) { it.id },
            wishes = wishes,
        )
    }

    val state: StateFlow<PreOwnedUiState> = combine(facts, loaded, choices, c.settings.settings) { known, l, ch, settings ->
        val all = known.stock?.watches.orEmpty()
        val dealers = Shops.preOwnedChoices(settings.trustedSellers).filter { it != Shops.ANALOG_SHIFT }
        val first = dealers.firstOrNull { it.name == settings.preOwnedDealer }
        PreOwnedUiState(
            loading = known.stock == null && l.problem == null,
            refreshing = l.busy && l.stock != null,
            choices = ch,
            watches = choose(all, ch, known.wanted),
            total = all.size,
            currency = known.stock?.currency ?: "USD",
            fetchedAt = known.stock?.fetchedAt,
            brands = known.brands,
            wanted = known.wanted,
            first = first,
            wishes = known.wishes,
            dealers = dealers.filter { it != first },
            problem = l.problem,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PreOwnedUiState())

    /** Called when the storefront comes into view: shows the saved stock at once, then fetches if that's old. */
    fun show() = viewModelScope.launch {
        if (loaded.value.stock == null) c.preOwned.saved().takeIf { it.watches.isNotEmpty() }?.let { s -> loaded.update { it.copy(stock = s) } }
        load(force = false)
    }

    fun refresh() = viewModelScope.launch { load(force = true) }

    private suspend fun load(force: Boolean) {
        if (loaded.value.busy) return
        loaded.update { it.copy(busy = true, problem = null) }
        try {
            val stock = c.preOwned.latest(force)
            loaded.update { it.copy(stock = stock) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loaded.update { it.copy(problem = "Couldn't reach Analog:Shift. Check your connection and try again.") }
        } finally {
            loaded.update { it.copy(busy = false) }
        }
    }

    fun setSort(sort: PreOwnedSort) = choices.update { it.copy(sort = sort) }
    fun setBrand(brand: String?) = choices.update { it.copy(brand = brand) }
    fun toggleVintage() = choices.update { it.copy(vintage = !it.vintage) }
    fun toggleWanted() = choices.update { it.copy(wanted = !it.wanted) }

    /** Only what's on the Wanted list, whatever was picked before: where a notification leads. */
    fun showWanted() = choices.update { PreOwnedChoices(wanted = true) }
    fun setQuery(query: String) = choices.update { it.copy(query = query) }

    /** Puts the model on the Wanted list, and follows this very listing's price as well. */
    fun want(w: PreOwnedWatch) = viewModelScope.launch {
        c.settings.markPreOwnedKnown(w.id)
        val known = w.reference.takeIf { it.isNotBlank() }?.let { c.catalog.findByReference(w.brand, it) }
        val id = known?.id ?: c.catalog.addCustom(CatalogWatchDto(brand = w.brand, model = w.name, reference = w.reference, imageUrl = w.imageUrl))
        val entry = known ?: c.catalog.get(id) ?: return@launch
        val item = c.collection.get(c.collection.addFromCatalog(entry, OwnershipStatus.WISHLIST)) ?: return@launch
        val tracker = c.prices.trackWanted(item)
        c.prices.addTrackedUrl(tracker, w.url)
        _messages.emit("Added ${w.fullName} to Wanted. You'll hear if this one is marked down.")
        runCatching { c.prices.refresh(tracker) }
    }

    companion object {
        internal fun choose(all: List<PreOwnedWatch>, ch: PreOwnedChoices, wanted: Set<Long>): List<PreOwnedWatch> {
            val words = SearchNormalizer.tokens(ch.query)
            val matching = all.filter { w ->
                (ch.brand == null || w.brand == ch.brand) && (!ch.vintage || w.vintage) && (!ch.wanted || w.id in wanted) &&
                    (ch.sort != PreOwnedSort.SALE || w.discountPercent != null) && (words.isEmpty() || matches(w, words))
            }
            return when (ch.sort) {
                PreOwnedSort.NEWEST -> matching
                PreOwnedSort.SALE -> matching.sortedByDescending { it.discountPercent ?: 0 }
                PreOwnedSort.LOW -> matching.sortedBy { it.price }
                PreOwnedSort.HIGH -> matching.sortedByDescending { it.price }
            }
        }

        private fun matches(w: PreOwnedWatch, words: List<String>): Boolean {
            val text = SearchNormalizer.normalize("${w.fullName} ${w.reference}")
            val compact by lazy { SearchNormalizer.compact(text) }
            return words.all { it in text || SearchNormalizer.compact(it).let { c -> c.length >= 3 && c in compact } }
        }
    }
}

internal class PreOwnedActions(
    val open: (String) -> Unit,
    val share: (PreOwnedWatch) -> Unit,
    /** Searches the app's database and dealers for the same model. */
    val lookUp: (PreOwnedWatch) -> Unit,
)

internal fun LazyGridScope.preOwnedSection(state: PreOwnedUiState, query: String, onQuery: (String) -> Unit, vm: PreOwnedViewModel, actions: PreOwnedActions) {
    val ch = state.choices
    if (state.first != null) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "po-first") { FirstStopCard(state.first, query, state.wishes, actions.open) }
        item(span = { GridItemSpan(maxLineSpan) }, key = "po-search") { SearchField(query, onQuery, "Brand, model or reference") }
    }
    item(span = { GridItemSpan(maxLineSpan) }, key = "po-dealer") {
        // The highlighted card is the user's first stop.
        ContentCard(container = if (state.first == null) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(if (state.first == null) Icons.Outlined.Verified else Icons.Outlined.Storefront, null)
                Column(Modifier.weight(1f)) {
                    Text(if (state.first == null) Shops.ANALOG_SHIFT.name else "In stock at ${Shops.ANALOG_SHIFT.name}", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(Shops.describe(Shops.ANALOG_SHIFT), style = MaterialTheme.typography.bodySmall)
                }
                AssistChip(onClick = { actions.open(Shops.ANALOG_SHIFT.homepage) }, label = { Text("Visit") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp)) })
            }
        }
    }
    if (state.first == null) item(span = { GridItemSpan(maxLineSpan) }, key = "po-search") { SearchField(query, onQuery, "Brand, model or reference") }
    item(span = { GridItemSpan(maxLineSpan) }, key = "po-filters") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Not a lazy row: that would keep its place when the Wanted chip arrives, leaving it out of sight.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Stays while it's on, also once the last match is sold: it's the only way to turn it off.
                if (state.wanted.isNotEmpty() || ch.wanted) FilterChip(ch.wanted, { vm.toggleWanted() }, { Text("On your Wanted list · ${state.wanted.size}") })
                PreOwnedSort.entries.forEach { s -> FilterChip(ch.sort == s, { vm.setSort(s) }, { Text(s.label) }) }
                FilterChip(ch.vintage, { vm.toggleVintage() }, { Text("Vintage") })
            }
            if (state.brands.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "all") { FilterChip(ch.brand == null, { vm.setBrand(null) }, { Text("All brands") }) }
                    items(state.brands, key = { it.first }) { (brand, n) ->
                        FilterChip(ch.brand == brand, { vm.setBrand(if (ch.brand == brand) null else brand) }, { Text("$brand · $n") })
                    }
                }
            }
        }
    }
    if (state.problem != null) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "po-problem") { MessageCard(state.problem, actionLabel = "Retry", onAction = { vm.refresh() }) }
    }
    if (state.watches.isEmpty() && state.problem == null) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "po-empty") {
            if (state.loading) LoadingBlock(label = "Getting Analog:Shift's stock…")
            else EmptyState(Icons.Outlined.Storefront, "Nothing in stock matches", "Try another brand or search, or look at the other dealers below.")
        }
    }
    items(state.watches, key = { "po:" + it.id }) { w ->
        PreOwnedCard(
            w, state.currency, wanted = w.id in state.wanted,
            onOpen = { actions.open(w.url) },
            actions = listOf(
                MenuAction("See it at Analog:Shift", Icons.AutoMirrored.Outlined.OpenInNew) { actions.open(w.url) },
                if (w.id in state.wanted) MenuAction("Already on your Wanted list", Icons.Outlined.FavoriteBorder, enabled = false) {}
                else MenuAction("Add to Wanted and watch its price", Icons.Outlined.FavoriteBorder) { vm.want(w) },
                MenuAction("Find this model elsewhere", Icons.Outlined.Search) { actions.lookUp(w) },
                MenuAction("Share", Icons.Outlined.Share) { actions.share(w) },
            ),
        )
    }
    if (state.dealers.isNotEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "po-dealers") {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("More trusted pre-owned dealers", style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    "Specialists and authorized dealers' certified pre-owned. eBay, Chrono24 and other places where anyone can list a watch are never used.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.dealers.forEach { shop ->
                        AssistChip(onClick = { actions.open(shop.homepage) }, label = { Text(shop.name) }, leadingIcon = { Icon(Icons.Outlined.Storefront, null, Modifier.size(18.dp)) })
                    }
                }
            }
        }
    }
}

/** The dealer the user looks at first. Its stock stays on its own site, so this is the shortest way to a given watch there. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FirstStopCard(shop: Shop, query: String, wishes: List<PreOwnedAlerts.Wish>, open: (String) -> Unit) {
    val term = query.trim()
    ContentCard(container = MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Verified, null)
            Column(Modifier.weight(1f)) {
                Text("Your pre-owned dealer", style = MaterialTheme.typography.labelLarge)
                Text(shop.name, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(Shops.describe(shop), style = MaterialTheme.typography.bodySmall)
            }
        }
        Button(
            onClick = { open(if (term.isEmpty()) shop.homepage else shop.searchLink(term)) },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.padding(vertical = 6.dp),
        ) {
            Icon(if (term.isEmpty()) Icons.AutoMirrored.Outlined.OpenInNew else Icons.Outlined.Search, null, Modifier.size(18.dp))
            Text(
                if (term.isEmpty()) "Browse ${shop.name}" else "Search ${shop.name} for “$term”",
                Modifier.padding(start = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (wishes.isNotEmpty()) {
            Text("Look for a watch on your Wanted list", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(wishes) { w ->
                    AssistChip(
                        onClick = { open(shop.searchLink(listOf(w.brand, w.reference.ifBlank { w.model }).joinToString(" "))) },
                        label = { Text("${w.brand} ${w.model}", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PreOwnedCard(w: PreOwnedWatch, currency: String, wanted: Boolean, onOpen: () -> Unit, actions: List<MenuAction>) {
    LongPressMenuBox(title = w.fullName, actions = actions, onClick = onOpen, shape = MaterialTheme.shapes.large) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Column {
                WatchArt(w.brand, w.imageUrl, Modifier.fillMaxWidth().aspectRatio(1f), shape = MaterialTheme.shapes.large)
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(w.brand.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(w.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 2.dp)) {
                        Text(Money.format(w.price, currency), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1)
                        w.discountPercent?.let { DealBadge("−$it%") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        w.was?.let {
                            Text(Money.format(it, currency), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = TextDecoration.LineThrough, maxLines = 1)
                        }
                        Text(
                            listOfNotNull(
                                if (wanted) "On your Wanted list" else null,
                                if (w.vintage) "Vintage" else null,
                                w.listedAt.takeIf { it > 0 && w.was == null && !wanted }?.let { Fmt.relative(it) },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (wanted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
