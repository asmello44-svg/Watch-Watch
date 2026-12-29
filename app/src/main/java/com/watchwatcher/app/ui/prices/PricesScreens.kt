package com.watchwatcher.app.ui.prices

import com.watchwatcher.app.ui.common.shareText
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchwatcher.app.data.db.ConditionFilter
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.specs.StructuredDataExtractor
import com.watchwatcher.app.ui.common.ConnectedChoice
import com.watchwatcher.app.ui.common.ContentCard
import com.watchwatcher.app.ui.common.DealBadge
import com.watchwatcher.app.ui.common.EmptyState
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.MessageCard
import com.watchwatcher.app.ui.common.SectionHeader
import com.watchwatcher.app.ui.common.StatTile
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.WhereToBuy
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.colorfulTopBarColors
import com.watchwatcher.app.ui.common.headerBrush
import com.watchwatcher.app.ui.common.openUrl
import com.watchwatcher.app.ui.common.readableWidth
import com.watchwatcher.app.ui.detail.OfferRow
import com.watchwatcher.app.ui.theme.WatchTheme
import com.watchwatcher.app.ui.common.LocalTabInView

@Composable
fun PricesScreen(
    notificationsAllowed: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenTracker: (Long) -> Unit,
    onTrackNew: () -> Unit,
    onOpenSettings: () -> Unit,
    onLookUp: (String) -> Unit = {},
    // Goes up each time a notification asks for the pre-owned watches on the Wanted list.
    preOwnedRequest: Int = 0,
) {
    val container = appContainer()
    val context = LocalContext.current
    val vm: PricesViewModel = viewModel { PricesViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val stockVm: PreOwnedViewModel = viewModel { PreOwnedViewModel(container) }
    val stock by stockVm.state.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(PricesSection.TRACKING) }
    var stockQuery by rememberSaveable { mutableStateOf("") }
    val preOwned = section == PricesSection.PRE_OWNED
    val refreshing = if (preOwned) stock.refreshing else state.refreshing
    val refresh: () -> Unit = { if (preOwned) stockVm.refresh() else vm.refreshAll() }
    // Each part keeps its own place in its list.
    val trackingGrid = rememberLazyGridState()
    val stockGrid = rememberLazyGridState()
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val pullState = rememberPullToRefreshState()

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { stockVm.setQuery(stockQuery); stockVm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(preOwned) { if (preOwned) stockVm.show() }
    var answeredRequest by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(preOwnedRequest) {
        if (preOwnedRequest <= answeredRequest) return@LaunchedEffect
        answeredRequest = preOwnedRequest
        section = PricesSection.PRE_OWNED
        stockQuery = ""
        stockVm.showWanted()
        stockGrid.scrollToItem(0)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                colors = colorfulTopBarColors(),
                modifier = Modifier.background(headerBrush()),
                title = { Text(if (preOwned) "Pre-owned" else "Price tracker") },
                subtitle = {
                    Text(
                        when {
                            !preOwned -> "${state.trackers.size} watches · checked every ${state.settings.priceCheckIntervalHours} h"
                            stock.total == 0 -> "From trusted dealers only"
                            else -> "${stock.total} watches in stock · updated ${Fmt.relative(stock.fetchedAt)}"
                        },
                    )
                },
                actions = {
                    IconButton(onClick = refresh, enabled = !refreshing) { Icon(Icons.Outlined.Refresh, if (preOwned) "Refresh the stock" else "Check all prices now") }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            if (!preOwned) ExtendedFloatingActionButton(
                onClick = onTrackNew,
                icon = { Icon(Icons.Outlined.Add, null) },
                text = { Text("Track a watch") },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = refresh,
            state = pullState,
            modifier = Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize(),
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(state = pullState, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter))
            },
        ) {
            LazyVerticalGrid(
                state = if (preOwned) stockGrid else trackingGrid,
                columns = GridCells.Adaptive(minSize = if (preOwned) 160.dp else 320.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "sections") {
                    ConnectedChoice(PricesSection.entries, section, { it.label }, { section = it }, Modifier.fillMaxWidth(), icon = { it.icon })
                }
                if (preOwned) {
                    preOwnedSection(
                        stock, stockQuery, { stockQuery = it; stockVm.setQuery(it) }, stockVm,
                        PreOwnedActions(
                            open = { context.openUrl(it) },
                            share = { context.shareText("${it.fullName}, ${Money.format(it.price, stock.currency)} at ${Shops.ANALOG_SHIFT.name}\n${it.url}", it.fullName) },
                            lookUp = { onLookUp("${it.brand} ${it.reference.ifBlank { it.name }}") },
                        ),
                    )
                    return@LazyVerticalGrid
                }
                if (!notificationsAllowed) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "notif") {
                        MessageCard(
                            "Notifications are off, so you won't hear about price drops and sales.",
                            icon = Icons.Outlined.NotificationsOff,
                            container = MaterialTheme.colorScheme.errorContainer,
                            actionLabel = "Turn on",
                            onAction = onRequestNotifications,
                        )
                    }
                }
                if (!state.loading && !state.settings.hasSerpApi && !state.settings.shopsHintDismissed) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "sources") {
                        ContentCard(container = MaterialTheme.colorScheme.tertiaryContainer) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Outlined.Storefront, null)
                                Text("Reputable shops only", style = MaterialTheme.typography.titleMediumEmphasized)
                            }
                            Text(
                                "Prices come from brand boutiques, your dealers and other authorized and pre-owned dealers. eBay, Chrono24 and other places where anyone can list a watch are never used. Add a SerpApi key to check more shop websites, or pin any shop's product page.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row {
                                TextButton(onClick = onOpenSettings) { Text("Choose shops") }
                                TextButton(onClick = vm::dismissShopsHint) { Text("Got it") }
                            }
                        }
                    }
                }
                if (state.deals.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "deals-h") {
                        SectionHeader("Deals right now", Modifier.padding(horizontal = 0.dp), subtitle = "On sale or at your target price")
                    }
                    items(state.deals, key = { "deal-${it.tracker.id}" }) { s -> TrackerCard(s, highlight = true) { onOpenTracker(s.tracker.id) } }
                }
                if (state.trackers.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "all-h") { SectionHeader("Tracking", Modifier.padding(horizontal = 0.dp)) }
                }
                items(state.trackers, key = { it.tracker.id }) { s -> TrackerCard(s, highlight = false) { onOpenTracker(s.tracker.id) } }
                if (!state.loading && state.trackers.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                        EmptyState(
                            Icons.Outlined.LocalOffer,
                            "No watches tracked yet",
                            "Pick a watch and we'll check brand boutiques, your dealer and other reputable shops for the best price, then notify you when it drops or goes on sale.",
                            actionLabel = "Track a watch",
                            onAction = onTrackNew,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackerCard(s: TrackerSummary, highlight: Boolean, onClick: () -> Unit) {
    val t = s.tracker
    val ext = WatchTheme.extended
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = if (highlight) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                WatchArt(t.brand, s.imageUrl, Modifier.size(56.dp), shape = MaterialTheme.shapes.medium)
                Column(Modifier.weight(1f)) {
                    Text(t.brand.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(t.model, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.reference, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(t.lastBestPrice?.let { Money.format(it, t.currency) } ?: "—", style = MaterialTheme.typography.titleLargeEmphasized)
                    s.changePercent?.let { pct ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (pct <= 0) Icons.AutoMirrored.Outlined.TrendingDown else Icons.AutoMirrored.Outlined.TrendingUp, null, Modifier.size(16.dp), tint = if (pct <= 0) ext.gain else ext.loss)
                            Text(Fmt.percent(pct), style = MaterialTheme.typography.labelMedium, color = if (pct <= 0) ext.gain else ext.loss)
                        }
                    }
                }
            }
            if (s.history.size >= 2) PriceChart(s.history, t.currency, height = 56.dp, showLabels = false)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                s.bestOffer?.discountPercent?.let { DealBadge("Sale −$it%") }
                t.targetPrice?.let { Text("Target ${Money.compact(it, t.currency)}", style = MaterialTheme.typography.labelMedium) }
                t.lastBestSource?.let { Text(if (s.bestOffer?.isPreOwned == true) "at $it, pre-owned" else "at $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                Text(if (t.enabled) "checked ${Fmt.relative(t.lastCheckedAt)}" else "paused", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---- Tracker detail --------------------------------------------------------------------------

@Composable
fun TrackerScreen(trackerId: Long, onBack: () -> Unit, onOpenWatch: (catalogId: String?, itemId: Long) -> Unit) {
    val container = appContainer()
    val vm: TrackerViewModel = viewModel { TrackerViewModel(container, trackerId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.deleted.collect { onBack() } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(state.tracker?.displayName ?: "Price tracker", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    state.tracker?.let { t ->
                        if (t.catalogId != null || t.collectionItemId != null) {
                            IconButton(onClick = { onOpenWatch(t.catalogId, t.collectionItemId ?: 0L) }) { Icon(Icons.Outlined.Watch, "Open watch") }
                        }
                    }
                    if (state.refreshing) LoadingIndicator(Modifier.size(40.dp)) else IconButton(onClick = vm::refresh) { Icon(Icons.Outlined.Refresh, "Check now") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Stop tracking") }
                },
            )
        },
    ) { padding ->
        val t = state.tracker
        if (t == null) {
            if (!state.loaded) LoadingBlock(Modifier.padding(padding)) else MessageCard("This tracker was removed.", Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        // imePadding: the keyboard shrinks the scrolling area, so the field being typed in scrolls
        // into view above it instead of staying hidden behind it.
        Box(Modifier.padding(padding).fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.readableWidth(900.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 4) {
                    StatTile("Best price", t.lastBestPrice?.let { Money.format(it, t.currency) } ?: "—", Modifier.weight(1f), supporting = t.lastBestSource, container = MaterialTheme.colorScheme.primaryContainer)
                    StatTile("Median", t.lastMedianPrice?.let { Money.format(it, t.currency) } ?: "—", Modifier.weight(1f), supporting = "${state.offers.size} offers")
                    StatTile("Lowest seen", t.lowestEverPrice?.let { Money.format(it, t.currency) } ?: "—", Modifier.weight(1f), container = MaterialTheme.colorScheme.tertiaryContainer)
                }
                ContentCard {
                    Text("Price history", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.size(8.dp))
                    PriceChart(state.history, t.currency, height = 200.dp)
                    Text("Checked ${Fmt.relative(t.lastCheckedAt)} · every ${state.settings.priceCheckIntervalHours} h in the background", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                t.lastError?.let { MessageCard(it) }

                AlertsCard(t, vm)
                ListingsCard(t.trackedUrls, vm)

                val (used, new) = remember(state.offers) { state.offers.partition { it.isPreOwned } }
                if (state.offers.isEmpty()) {
                    SectionHeader("Offers", Modifier.padding(horizontal = 0.dp), subtitle = "From reputable shops only")
                    Text("No offers found yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                listOf("New" to new, "Pre-owned" to used).forEach { (title, offers) ->
                    if (offers.isNotEmpty()) {
                        SectionHeader(title, Modifier.padding(horizontal = 0.dp), subtitle = if (offers.size == 1) "1 offer from a reputable shop" else "${offers.size} offers from reputable shops")
                        offers.forEach { OfferRow(it, yourDealer = state.settings.isYourDealer(it.seller, it.url, t.brand)) }
                    }
                }

                WhereToBuy(t.brand, t.model, t.reference, limit = 8)
                Spacer(Modifier.size(32.dp))
            }
        }
    }

    if (confirmDelete && LocalTabInView.current) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Stop tracking?") },
            text = { Text("Price history for this watch will be deleted.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete() }) { Text("Stop tracking") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AlertsCard(t: com.watchwatcher.app.data.db.PriceTrackerEntity, vm: TrackerViewModel) {
    var target by remember(t.id, t.targetPrice) { mutableStateOf(t.targetPrice?.toLong()?.toString().orEmpty()) }
    var query by remember(t.id, t.query) { mutableStateOf(t.query) }
    ContentCard {
        Text("Alerts", style = MaterialTheme.typography.titleMediumEmphasized)
        Spacer(Modifier.size(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = target,
                onValueChange = { target = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                label = { Text("Target price (${t.currency})") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(onClick = { vm.setTarget(StructuredDataExtractor.parsePrice(target)) }, shapes = ButtonDefaults.shapes()) { Text("Set") }
        }
        ListItem(headlineContent = { Text("Notify on price drops") }, supportingContent = { Text("When the best reputable price falls") }, trailingContent = { Switch(t.notifyOnAnyDrop, vm::setNotifyDrops) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent))
        ListItem(headlineContent = { Text("Notify on sales") }, supportingContent = { Text("When a seller marks it down from its list price") }, trailingContent = { Switch(t.notifyOnSale, vm::setNotifySales) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent))
        ListItem(headlineContent = { Text("Check in the background") }, trailingContent = { Switch(t.enabled, vm::setEnabled) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent))
        Text("Condition", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        ConnectedChoice(
            options = ConditionFilter.entries,
            selected = t.condition,
            label = { when (it) { ConditionFilter.ANY -> "Any"; ConditionFilter.NEW -> "New"; ConditionFilter.PRE_OWNED -> "Pre-owned" } },
            onSelect = vm::setCondition,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, { query = it }, label = { Text("Search terms") }, singleLine = true, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.setQuery(query) }, enabled = query != t.query) { Text("Save") }
        }
    }
}

@Composable
private fun ListingsCard(urls: List<String>, vm: TrackerViewModel) {
    var newUrl by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    ContentCard {
        Text("Tracked listings", style = MaterialTheme.typography.titleMediumEmphasized)
        Text("Add product pages from any retailer; their price is re-read on every check.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        urls.forEach { url ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { context.openUrl(url) }, modifier = Modifier.weight(1f)) {
                    Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { vm.removeUrl(url) }) { Icon(Icons.Outlined.Delete, "Remove listing") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(newUrl, { newUrl = it }, label = { Text("https://…") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            FilledTonalButton(onClick = { vm.addUrl(newUrl.trim()); newUrl = "" }, enabled = newUrl.startsWith("http"), shapes = ButtonDefaults.shapes()) { Text("Add") }
        }
        Spacer(Modifier.width(1.dp))
    }
}
