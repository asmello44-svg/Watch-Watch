package com.watchwatcher.app.ui.wanted

import com.watchwatcher.app.ui.share.ShareTarget
import com.watchwatcher.app.ui.share.LocalSharing
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import com.watchwatcher.app.ui.common.MenuAction
import com.watchwatcher.app.ui.common.LongPressMenuBox
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import com.watchwatcher.app.ui.common.colorfulTopBarColors
import com.watchwatcher.app.ui.common.headerBrush
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.ui.common.DealBadge
import com.watchwatcher.app.ui.common.EmptyState
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.MessageCard
import com.watchwatcher.app.ui.common.StatTile
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.openUrl
import kotlinx.coroutines.launch
import com.watchwatcher.app.ui.common.LocalTabInView

/** The watches the user wants, with their best price at reputable shops and where to buy them. */
@Composable
fun WantedScreen(
    notificationsAllowed: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenItem: (itemId: Long, catalogId: String?) -> Unit,
    onBought: (itemId: Long) -> Unit,
    onSearch: () -> Unit,
    onImport: () -> Unit,
    onAddManual: () -> Unit,
    onOpenSettings: () -> Unit,
    onCompare: (first: String) -> Unit = {},
) {
    val container = appContainer()
    val vm: WantedViewModel = viewModel { WantedViewModel(container) }
    val sharing = LocalSharing.current
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val pullState = rememberPullToRefreshState()
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<WantedEntry?>(null) }
    BackHandler(fabExpanded) { fabExpanded = false }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is WantedEvent.Message -> launch { snackbar.showSnackbar(e.text) }
                is WantedEvent.Bought -> onBought(e.itemId)
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                colors = colorfulTopBarColors(),
                modifier = Modifier.background(headerBrush()),
                title = { Text("Wanted") },
                subtitle = {
                    Text(
                        when {
                            state.entries.isEmpty() -> "Watches you'd like to own"
                            state.deals > 0 -> "${state.entries.size} watches · ${state.deals} at a great price now"
                            else -> "${state.entries.size} watches · prices checked automatically"
                        },
                    )
                },
                actions = {
                    if (state.entries.isNotEmpty()) {
                        IconButton(onClick = { sharing?.open(ShareTarget.MyList(owned = false)) }) { Icon(Icons.Outlined.Share, "Share my Wanted list") }
                    }
                    WantedSortMenu(state.sort, vm::setSort)
                    if (state.entries.size >= 2) {
                        IconButton(onClick = { onCompare("") }) { Icon(Icons.AutoMirrored.Outlined.CompareArrows, "Compare watches") }
                    }
                    IconButton(onClick = vm::refreshAll, enabled = !state.refreshing) { Icon(Icons.Outlined.Refresh, "Check prices now") }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            FloatingActionButtonMenu(
                expanded = fabExpanded,
                button = {
                    ToggleFloatingActionButton(
                        modifier = Modifier
                            .semantics {
                                traversalIndex = -1f
                                stateDescription = if (fabExpanded) "Expanded" else "Collapsed"
                                contentDescription = "Add a wanted watch"
                            }
                            .animateFloatingActionButton(visible = true, alignment = Alignment.BottomEnd),
                        checked = fabExpanded,
                        onCheckedChange = { fabExpanded = !fabExpanded },
                    ) {
                        val icon = if (checkedProgress > 0.5f) Icons.Filled.Close else Icons.Filled.Add
                        Icon(icon, contentDescription = null, modifier = Modifier.animateIcon({ checkedProgress }))
                    }
                },
            ) {
                FloatingActionButtonMenuItem(
                    onClick = { fabExpanded = false; onSearch() },
                    icon = { Icon(Icons.Outlined.Search, null) },
                    text = { Text("Search for a model") },
                )
                FloatingActionButtonMenuItem(
                    onClick = { fabExpanded = false; onImport() },
                    icon = { Icon(Icons.Outlined.AddLink, null) },
                    text = { Text("Import from a website link") },
                )
                FloatingActionButtonMenuItem(
                    onClick = { fabExpanded = false; onAddManual() },
                    icon = { Icon(Icons.Outlined.EditNote, null) },
                    text = { Text("Add manually") },
                )
            }
        },
    ) { padding ->
        if (state.loading) {
            LoadingBlock(Modifier.padding(padding))
            return@Scaffold
        }
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = vm::refreshAll,
            state = pullState,
            modifier = Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize(),
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(state = pullState, isRefreshing = state.refreshing, modifier = Modifier.align(Alignment.TopCenter))
            },
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 320.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (!notificationsAllowed && state.entries.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "notif") {
                        MessageCard(
                            "Notifications are off, so you won't hear when a wanted watch goes on sale.",
                            icon = Icons.Outlined.NotificationsOff,
                            container = MaterialTheme.colorScheme.errorContainer,
                            actionLabel = "Turn on",
                            onAction = onRequestNotifications,
                        )
                    }
                }
                if (state.entries.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "stats") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("Wanted", state.entries.size.toString(), Modifier.weight(1f), supporting = "${state.priced} priced")
                            StatTile(
                                "Deals now",
                                state.deals.toString(),
                                Modifier.weight(1f),
                                supporting = "on sale or at target",
                                container = if (state.deals > 0) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            )
                            StatTile(
                                "All of them",
                                if (state.priced == 0) "—" else Money.compact(state.totalBest, state.currency),
                                Modifier.weight(1f),
                                supporting = "at best prices",
                                container = MaterialTheme.colorScheme.primaryContainer,
                            )
                        }
                    }
                } else {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                        EmptyState(
                            Icons.Outlined.FavoriteBorder,
                            "Nothing on your Wanted list yet",
                            "Search for a model and tap Wanted. Watch-Watcher tracks its price at brand boutiques, your dealer and other reputable shops and notifies you when it goes on sale.",
                            actionLabel = "Search for a model",
                            onAction = onSearch,
                        )
                    }
                }
                items(state.entries, key = { it.item.id }) { entry ->
                    WantedCard(
                        entry = entry,
                        currency = state.currency,
                        onClick = { onOpenItem(entry.item.id, entry.item.catalogId) },
                        onTrack = { vm.track(entry) },
                        onBought = { vm.markBought(entry) },
                        onRemove = { confirmRemove = entry },
                        menu = listOf(
                            MenuAction("View details", Icons.Outlined.Visibility) { onOpenItem(entry.item.id, entry.item.catalogId) },
                            MenuAction("I bought it", Icons.Outlined.CheckCircle) { vm.markBought(entry) },
                            if (entry.tracker == null) MenuAction("Track its price", Icons.Outlined.NotificationsActive) { vm.track(entry) }
                            else MenuAction("Check price now", Icons.Outlined.Refresh) { vm.checkNow(entry) },
                            MenuAction("Compare", Icons.AutoMirrored.Outlined.CompareArrows) { onCompare("item:${entry.item.id}") },
                            MenuAction("Share", Icons.Outlined.Share) { sharing?.watch(entry.item.id) },
                            MenuAction("Show QR code", Icons.Outlined.QrCode2) { sharing?.qr(entry.item.id) },
                            MenuAction("Remove from Wanted", Icons.Outlined.Delete, destructive = true) { confirmRemove = entry },
                        ),
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    confirmRemove?.takeIf { LocalTabInView.current }?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove from Wanted?") },
            text = { Text("${entry.item.brand} ${entry.item.model} will be removed from your Wanted list. Its price alerts stop too.") },
            confirmButton = { TextButton(onClick = { confirmRemove = null; vm.remove(entry) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun WantedCard(
    entry: WantedEntry,
    currency: String,
    onClick: () -> Unit,
    onTrack: () -> Unit,
    onBought: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    menu: List<MenuAction> = emptyList(),
) {
    val context = LocalContext.current
    val item = entry.item
    val priceCurrency = entry.bestOffer?.currency ?: entry.tracker?.currency ?: currency
    LongPressMenuBox(
        title = "${item.brand} ${item.model}",
        actions = menu,
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = if (entry.isDeal) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                WatchArt(item.brand, entry.imageUrl, Modifier.size(72.dp), shape = MaterialTheme.shapes.large)
                Column(Modifier.weight(1f)) {
                    Text(item.brand.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    Text(item.displayName.removePrefix(item.brand).trim().ifBlank { item.model }, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (item.reference.isNotBlank()) {
                        Text(item.reference, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                CardMenu(onBought = onBought, onRemove = onRemove)
            }

            val tracker = entry.tracker
            if (tracker == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Not tracking prices yet", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    FilledTonalButton(onClick = onTrack, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(18.dp)); Text("  Track")
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("Best price", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(entry.bestPrice?.let { Money.format(it, priceCurrency) } ?: "Checking…", style = MaterialTheme.typography.headlineSmallEmphasized)
                        (entry.bestOffer?.seller ?: tracker.lastBestSource)?.let {
                            Text("at $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        entry.bestOffer?.discountPercent?.let { DealBadge("Sale −$it%") }
                        if (entry.atTarget) DealBadge("At your target")
                        entry.target?.let { Text("Target ${Money.compact(it, priceCurrency)}", style = MaterialTheme.typography.labelMedium) }
                    }
                }
                entry.progressToTarget?.let { progress ->
                    LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    val gap = (entry.bestPrice ?: 0.0) - (entry.target ?: 0.0)
                    Text(
                        if (gap <= 0) "At or below your target" else "${Money.format(gap, priceCurrency)} above your target",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (entry.target == null) {
                    Text(
                        "Set a target price to get an alert when it's reached · checked ${Fmt.relative(tracker.lastCheckedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val buyUrl = entry.bestOffer?.url
                if (buyUrl != null) {
                    FilledTonalButton(onClick = { context.openUrl(buyUrl) }, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Outlined.ShoppingBag, null, Modifier.size(18.dp)); Text("  Best offer")
                    }
                }
                entry.shop?.let { shop ->
                    OutlinedButton(onClick = { context.openUrl(shop.url) }, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Outlined.Storefront, null, Modifier.size(18.dp)); Text("  ${shop.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun CardMenu(onBought: () -> Unit, onRemove: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "More options") }
        DropdownMenu(expanded = open && LocalTabInView.current, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("I bought it") },
                leadingIcon = { Icon(Icons.Outlined.CheckCircle, null) },
                onClick = { open = false; onBought() },
            )
            DropdownMenuItem(
                text = { Text("Remove from Wanted") },
                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                onClick = { open = false; onRemove() },
            )
        }
    }
}

@Composable
private fun WantedSortMenu(current: WantedSort, onSelect: (WantedSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "Sort") }
        DropdownMenu(expanded = open && LocalTabInView.current, onDismissRequest = { open = false }) {
            WantedSort.entries.forEach { s ->
                DropdownMenuItem(
                    text = { Text(s.label) },
                    onClick = { onSelect(s); open = false },
                    trailingIcon = { if (s == current) Icon(Icons.Outlined.CheckCircle, null) },
                )
            }
        }
    }
}
