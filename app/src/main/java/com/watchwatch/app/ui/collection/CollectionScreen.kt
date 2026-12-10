package com.watchwatch.app.ui.collection

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchwatch.app.data.collection.CollectionStats
import com.watchwatch.app.data.db.CollectionItemEntity
import com.watchwatch.app.data.db.OwnershipStatus
import com.watchwatch.app.data.price.Money
import com.watchwatch.app.ui.common.ConnectedChoice
import com.watchwatch.app.ui.common.EmptyState
import com.watchwatch.app.ui.common.LoadingBlock
import com.watchwatch.app.ui.common.Fmt
import com.watchwatch.app.ui.common.MessageCard
import com.watchwatch.app.ui.common.StatTile
import com.watchwatch.app.ui.common.WatchArt
import com.watchwatch.app.ui.common.appContainer
import com.watchwatch.app.ui.theme.WatchTheme

@Composable
fun CollectionScreen(
    onOpenItem: (Long) -> Unit,
    onAddManual: (wishlist: Boolean) -> Unit,
    onSearch: () -> Unit,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val container = appContainer()
    val vm: CollectionViewModel = viewModel { CollectionViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    BackHandler(fabExpanded) { fabExpanded = false }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("My collection") },
                subtitle = {
                    val s = state.stats
                    Text(
                        if (s.ownedCount == 0) "Start your watch box" else
                            "${s.ownedCount} watches · est. ${Money.format(s.estimatedValue, state.currency)}",
                    )
                },
                actions = {
                    SortMenu(state.sort, vm::setSort)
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
                                contentDescription = "Add a watch"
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
                    text = { Text("Search the watch database") },
                )
                FloatingActionButtonMenuItem(
                    onClick = { fabExpanded = false; onImport() },
                    icon = { Icon(Icons.Outlined.AddLink, null) },
                    text = { Text("Import from a website link") },
                )
                FloatingActionButtonMenuItem(
                    onClick = { fabExpanded = false; onAddManual(state.filter == OwnershipStatus.WISHLIST) },
                    icon = { Icon(Icons.Outlined.EditNote, null) },
                    text = { Text("Add manually") },
                )
            }
        },
    ) { padding ->
        // Wait for the first load: if the grid were shown empty first, the stats header would be
        // inserted above the anchored first item and start out scrolled off-screen.
        if (state.loading) {
            LoadingBlock(Modifier.padding(padding))
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 172.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (state.stats.ownedCount > 0) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "stats") {
                    StatsHeader(state.stats, state.currency, onOpenItem)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "filter") {
                ConnectedChoice(
                    options = OwnershipStatus.entries,
                    selected = state.filter,
                    label = {
                        val n = when (it) {
                            OwnershipStatus.OWNED -> state.stats.ownedCount
                            OwnershipStatus.WISHLIST -> state.stats.wishlistCount
                            OwnershipStatus.SOLD -> state.stats.soldCount
                        }
                        "${it.label()} · $n"
                    },
                    icon = {
                        when (it) {
                            OwnershipStatus.OWNED -> Icons.Outlined.Watch
                            OwnershipStatus.WISHLIST -> Icons.Outlined.FavoriteBorder
                            OwnershipStatus.SOLD -> Icons.Outlined.Sell
                        }
                    },
                    onSelect = vm::setFilter,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
            }
            if (!state.loading && state.items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    when (state.filter) {
                        OwnershipStatus.OWNED -> EmptyState(
                            Icons.Outlined.Inventory2,
                            "Your watch box is empty",
                            "Search the database, import a manufacturer page, or add a watch by hand. Specs, value and wrist time are tracked automatically.",
                            actionLabel = "Find a watch",
                            onAction = onSearch,
                        )
                        OwnershipStatus.WISHLIST -> EmptyState(
                            Icons.Outlined.FavoriteBorder,
                            "Nothing on the wishlist yet",
                            "Add grails here and track their prices to get notified when they go on sale.",
                            actionLabel = "Browse watches",
                            onAction = onSearch,
                        )
                        OwnershipStatus.SOLD -> EmptyState(Icons.Outlined.Sell, "No sold watches", "Watches you mark as sold keep their history here.")
                    }
                }
            }
            items(state.items, key = { it.id }) { item ->
                WatchCard(
                    item = item,
                    currency = state.currency,
                    wearCount = state.stats.wearCounts[item.id] ?: 0,
                    wornToday = item.id in state.stats.wornToday,
                    onClick = { onOpenItem(item.id) },
                    onToggleWorn = { vm.toggleWorn(item.id) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

fun OwnershipStatus.label() = when (this) {
    OwnershipStatus.OWNED -> "Owned"
    OwnershipStatus.WISHLIST -> "Wishlist"
    OwnershipStatus.SOLD -> "Sold"
}

@Composable
private fun SortMenu(current: CollectionSort, onSelect: (CollectionSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "Sort") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CollectionSort.entries.forEach { s ->
                DropdownMenuItem(
                    text = { Text(s.label) },
                    onClick = { onSelect(s); open = false },
                    trailingIcon = { if (s == current) Icon(Icons.Outlined.CheckCircle, null) },
                )
            }
        }
    }
}

@Composable
private fun StatsHeader(stats: CollectionStats, currency: String, onOpenItem: (Long) -> Unit) {
    val ext = WatchTheme.extended
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = 4) {
            val gainPct = stats.gainPercent
            StatTile(
                label = "Estimated value",
                value = Money.format(stats.estimatedValue, currency),
                supporting = gainPct?.let { "${Fmt.percent(it)} vs. ${Money.compact(stats.totalPaid, currency)} paid" },
                supportingColor = if ((gainPct ?: 0.0) >= 0) ext.gain else ext.loss,
                container = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.weight(1.4f),
            )
            StatTile(
                label = "Watches",
                value = stats.ownedCount.toString(),
                supporting = "${stats.brands.size} brands",
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Wrist time",
                value = "${stats.wearsLast30Days} days",
                supporting = "last 30 days",
                container = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.weight(1f),
            )
        }
        if (stats.brands.isNotEmpty()) BrandBar(stats)
        stats.mostWorn?.let { (item, count) ->
            Surface(
                onClick = { onOpenItem(item.id) },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WatchArt(item.brand, item.imageUri, Modifier.size(48.dp), shape = CircleShape)
                    Column(Modifier.weight(1f)) {
                        Text("Most worn this month", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(item.displayName, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("$count days", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
        if (stats.serviceDue.isNotEmpty()) {
            MessageCard(
                text = "Service due soon: " + stats.serviceDue.joinToString { it.displayName },
                icon = Icons.Outlined.Build,
                container = MaterialTheme.colorScheme.tertiaryContainer,
            )
        }
    }
}

@Composable
private fun BrandBar(stats: CollectionStats) {
    val colors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.outline,
    )
    val top = stats.brands.take(5)
    val other = stats.brands.drop(5).sumOf { it.count }
    val segments = top.map { it.brand to it.count } + if (other > 0) listOf("Other" to other) else emptyList()
    val total = segments.sumOf { it.second }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            segments.forEachIndexed { i, (_, count) ->
                Box(Modifier.weight(count.toFloat() / total).fillMaxSize().clip(CircleShape).background(colors[i % colors.size]))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            segments.forEachIndexed { i, (brand, count) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(colors[i % colors.size]))
                    Spacer(Modifier.width(6.dp))
                    Text("$brand · $count", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun WatchCard(
    item: CollectionItemEntity,
    currency: String,
    wearCount: Int,
    wornToday: Boolean,
    onClick: () -> Unit,
    onToggleWorn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Box {
            WatchArt(item.brand, item.imageUri, Modifier.fillMaxWidth().aspectRatio(1f).padding(8.dp), shape = MaterialTheme.shapes.medium)
            if (item.status == OwnershipStatus.OWNED) {
                FilledIconToggleButton(
                    checked = wornToday,
                    onCheckedChange = { onToggleWorn() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(14.dp),
                ) {
                    Icon(if (wornToday) Icons.Outlined.CheckCircle else Icons.Outlined.Watch, if (wornToday) "Worn today" else "Mark as worn today")
                }
            }
        }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.brand.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            Text(item.nickname?.takeIf { it.isNotBlank() } ?: item.model, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.reference.isNotBlank()) {
                Text(item.reference, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val value = item.estimatedValue ?: item.purchasePrice
                Text(
                    value?.let { Money.compact(it, currency) } ?: "No price",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                    modifier = Modifier.weight(1f),
                )
                if (wearCount > 0) Text("$wearCount× worn", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
