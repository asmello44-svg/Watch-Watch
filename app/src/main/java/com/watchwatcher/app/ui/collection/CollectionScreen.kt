package com.watchwatcher.app.ui.collection

import androidx.compose.material.icons.outlined.DocumentScanner
import com.watchwatcher.app.ui.share.ShareTarget
import com.watchwatcher.app.ui.share.LocalSharing
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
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
import com.watchwatcher.app.ui.common.MenuAction
import com.watchwatcher.app.ui.common.LongPressMenuBox
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchwatcher.app.ui.common.colorfulTopBarColors
import com.watchwatcher.app.ui.common.headerBrush
import com.watchwatcher.app.ui.theme.softened
import com.watchwatcher.app.data.collection.CollectionStats
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.ui.common.ConnectedChoice
import com.watchwatcher.app.ui.common.EmptyState
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.theme.WatchTheme
import com.watchwatcher.app.ui.common.LocalTabInView

@Composable
fun CollectionScreen(
    onOpenItem: (Long) -> Unit,
    onAddManual: () -> Unit,
    onSnap: () -> Unit,
    onSearch: () -> Unit,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
    onEditItem: (Long) -> Unit = {},
    onCompare: (String) -> Unit = {},
) {
    val container = appContainer()
    val vm: CollectionViewModel = viewModel { CollectionViewModel(container) }
    val sharing = LocalSharing.current
    val state by vm.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    BackHandler(fabExpanded) { fabExpanded = false }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                colors = colorfulTopBarColors(),
                modifier = Modifier.background(headerBrush()),
                title = { Text("My collection") },
                subtitle = {
                    val s = state.stats
                    val greeting = remember { greeting() }
                    Text(if (s.ownedCount == 0) "$greeting · start your watch box" else "$greeting · ${s.ownedCount} ${if (s.ownedCount == 1) "watch" else "watches"}")
                },
                actions = {
                    if (state.stats.ownedCount > 0) {
                        IconButton(onClick = { sharing?.open(ShareTarget.MyList(wanted = false)) }) { Icon(Icons.Outlined.Share, "Share my watches") }
                    }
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
                    onClick = { fabExpanded = false; onSnap() },
                    icon = { Icon(Icons.Outlined.DocumentScanner, null) },
                    text = { Text("Snap its card or receipt") },
                )
                FloatingActionButtonMenuItem(
                    onClick = { fabExpanded = false; onAddManual() },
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
                    HomeHeader(state.stats, state.currency, state::imageFor, onOpenItem, onWear = vm::toggleWorn)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "section") {
                Text(
                    "Your watches",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    modifier = Modifier.padding(top = if (state.stats.ownedCount > 0) 8.dp else 0.dp),
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "filter") {
                ConnectedChoice(
                    options = listOf(OwnershipStatus.OWNED, OwnershipStatus.SOLD),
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
                        else -> EmptyState(Icons.Outlined.Sell, "No sold watches", "Watches you mark as sold keep their history here.")
                    }
                }
            }
            items(state.items, key = { it.id }) { item ->
                WatchCard(
                    item = item,
                    imageUrl = state.imageFor(item),
                    currency = state.currency,
                    wearCount = state.stats.wearCounts[item.id] ?: 0,
                    wornToday = item.id in state.stats.wornToday,
                    onClick = { onOpenItem(item.id) },
                    onToggleWorn = { vm.toggleWorn(item.id) },
                    menu = buildList {
                        add(MenuAction("View details", Icons.Outlined.Visibility) { onOpenItem(item.id) })
                        if (item.status == OwnershipStatus.OWNED) {
                            val worn = item.id in state.stats.wornToday
                            add(MenuAction(if (worn) "Not worn today" else "Wear it today", if (worn) Icons.Outlined.CheckCircle else Icons.Outlined.Watch) { vm.toggleWorn(item.id) })
                        }
                        add(MenuAction("Share", Icons.Outlined.Share) { sharing?.watch(item.id) })
                        add(MenuAction("Show QR code", Icons.Outlined.QrCode2) { sharing?.qr(item.id) })
                        add(MenuAction("Edit details", Icons.Outlined.Edit) { onEditItem(item.id) })
                        add(MenuAction("Compare", Icons.AutoMirrored.Outlined.CompareArrows) { onCompare("item:${item.id}") })
                        when (item.status) {
                            OwnershipStatus.OWNED -> add(MenuAction("Mark as sold", Icons.Outlined.Sell) { vm.setStatus(item, OwnershipStatus.SOLD) })
                            OwnershipStatus.SOLD -> add(MenuAction("Back in my collection", Icons.Outlined.Inventory2) { vm.setStatus(item, OwnershipStatus.OWNED) })
                            OwnershipStatus.WISHLIST -> add(MenuAction("I bought it", Icons.Outlined.CheckCircle) { vm.setStatus(item, OwnershipStatus.OWNED) })
                        }
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

fun OwnershipStatus.label() = when (this) {
    OwnershipStatus.OWNED -> "Owned"
    OwnershipStatus.WISHLIST -> "Wanted"
    OwnershipStatus.SOLD -> "Sold"
}

@Composable
private fun SortMenu(current: CollectionSort, onSelect: (CollectionSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "Sort") }
        DropdownMenu(expanded = open && LocalTabInView.current, onDismissRequest = { open = false }) {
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

/** "Good morning" / "Good afternoon" / "Good evening", by the phone's clock. */
private fun greeting(hour: Int = java.time.LocalTime.now().hour): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

/** The top of the home page: today's watch, a summary of the collection, and what's coming up. */
@Composable
private fun HomeHeader(
    stats: CollectionStats,
    currency: String,
    imageFor: (CollectionItemEntity) -> String?,
    onOpenItem: (Long) -> Unit,
    onWear: (Long) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BoxWithConstraints {
            if (maxWidth >= 720.dp) {
                // Wide windows (Googlebook, tablets): side by side.
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TodayCard(stats, imageFor, onOpenItem, onWear, Modifier.weight(1f).fillMaxHeight())
                    SummaryCard(stats, currency, imageFor, onOpenItem, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TodayCard(stats, imageFor, onOpenItem, onWear)
                    SummaryCard(stats, currency, imageFor, onOpenItem)
                }
            }
        }
        ComingUp(stats)
    }
}

/** The watch on the wrist today or, before one is logged, the one that has waited longest. */
@Composable
private fun TodayCard(
    stats: CollectionStats,
    imageFor: (CollectionItemEntity) -> String?,
    onOpenItem: (Long) -> Unit,
    onWear: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val watch = stats.wearingToday ?: stats.suggestion ?: return
    val wearing = stats.wearingToday != null
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = { onOpenItem(watch.id) },
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = c.primaryContainer,
        contentColor = c.onPrimaryContainer,
    ) {
        Row(
            Modifier
                .background(Brush.linearGradient(listOf(c.primaryContainer, c.primaryContainer.softened(0.45f))))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            WatchArt(watch.brand, imageFor(watch), Modifier.size(112.dp), shape = MaterialTheme.shapes.large)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (wearing) "On your wrist today" else "What are you wearing today?",
                    style = MaterialTheme.typography.labelLarge,
                    color = c.onPrimaryContainer.copy(alpha = 0.75f),
                )
                Text(watch.brand.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.primary, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                Text(
                    watch.nickname?.takeIf { it.isNotBlank() } ?: watch.model,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val worn = stats.wearCounts[watch.id] ?: 0
                Text(
                    when {
                        wearing -> if (worn <= 1) "First day on the wrist" else "On the wrist $worn days so far"
                        else -> idleText(stats.suggestionIdleDays)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onPrimaryContainer.copy(alpha = 0.8f),
                )
                if (!wearing) {
                    Button(
                        onClick = { onWear(watch.id) },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = ButtonDefaults.SmallContentPadding,
                        modifier = Modifier.padding(top = 8.dp).heightIn(min = 40.dp),
                    ) {
                        Icon(Icons.Outlined.Watch, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Wear it today")
                    }
                }
            }
        }
    }
}

private fun idleText(days: Long?): String = when {
    days == null -> "Not worn yet"
    days <= 1L -> "Last worn yesterday"
    days < 60 -> "Last worn $days days ago"
    else -> "Last worn ${days / 30} months ago"
}

/** Value, size and wrist time in one calm card, with the brand mix and the most-worn watch. */
@Composable
private fun SummaryCard(
    stats: CollectionStats,
    currency: String,
    imageFor: (CollectionItemEntity) -> String?,
    onOpenItem: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = c.surfaceContainerLow) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                SummaryStat("Value", Money.compact(stats.estimatedValue, currency), Modifier.weight(1.25f)) {
                    stats.gainPercent?.let { GainPill(it) }
                }
                VerticalDivider(Modifier.padding(horizontal = 12.dp), color = c.outlineVariant)
                SummaryStat("Watches", stats.ownedCount.toString(), Modifier.weight(1f)) {
                    Text("${stats.brands.size} ${if (stats.brands.size == 1) "brand" else "brands"}", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                }
                VerticalDivider(Modifier.padding(horizontal = 12.dp), color = c.outlineVariant)
                SummaryStat("Wrist time", "${stats.wearsLast30Days} ${if (stats.wearsLast30Days == 1) "day" else "days"}", Modifier.weight(1f)) {
                    Text("last 30 days", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                }
            }
            if (stats.brands.isNotEmpty()) BrandBar(stats)
            stats.mostWorn?.let { (item, count) ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onOpenItem(item.id) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WatchArt(item.brand, imageFor(item), Modifier.size(40.dp), shape = CircleShape)
                    Column(Modifier.weight(1f)) {
                        Text("Most worn this month", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                        Text(item.displayName, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("$count ${if (count == 1) "day" else "days"}", style = MaterialTheme.typography.labelLargeEmphasized, color = c.primary)
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, modifier: Modifier = Modifier, supporting: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
        supporting()
    }
}

/** The collection's value against what was paid, as a small colored pill. */
@Composable
private fun GainPill(percent: Double) {
    val ext = WatchTheme.extended
    val up = percent >= 0
    Surface(
        shape = CircleShape,
        color = if (up) ext.gainContainer else MaterialTheme.colorScheme.errorContainer,
        contentColor = if (up) ext.gain else MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Text(
            "${if (up) "▲" else "▼"} ${"%.1f".format(kotlin.math.abs(percent))}%",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            maxLines = 1,
        )
    }
}

/** Services and warranties coming up, as quiet rows rather than loud banners. */
@Composable
private fun ComingUp(stats: CollectionStats) {
    if (stats.serviceDue.isEmpty() && stats.warrantyEnding.isEmpty()) return
    val c = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = c.surfaceContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (stats.serviceDue.isNotEmpty()) ComingUpRow(Icons.Outlined.Build, "Service due soon", stats.serviceDue.joinToString { it.displayName })
            if (stats.warrantyEnding.isNotEmpty()) ComingUpRow(Icons.Outlined.VerifiedUser, "Warranty ending soon", stats.warrantyEnding.joinToString { it.displayName })
        }
    }
}

@Composable
private fun ComingUpRow(icon: ImageVector, title: String, detail: String) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(c.tertiaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = c.onTertiaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BrandBar(stats: CollectionStats) {
    val c = MaterialTheme.colorScheme
    val colors = listOf(c.primary, c.tertiary, c.secondary, c.primary.copy(alpha = 0.5f), c.tertiary.copy(alpha = 0.5f), c.outlineVariant)
    val top = stats.brands.take(5)
    val other = stats.brands.drop(5).sumOf { it.count }
    val segments = top.map { it.brand to it.count } + if (other > 0) listOf("Other" to other) else emptyList()
    val total = segments.sumOf { it.second }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            segments.forEachIndexed { i, (_, count) ->
                Box(Modifier.weight(count.toFloat() / total).fillMaxSize().clip(CircleShape).background(colors[i % colors.size]))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            segments.forEachIndexed { i, (brand, count) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors[i % colors.size]))
                    Spacer(Modifier.width(6.dp))
                    Text("$brand · $count", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun WatchCard(
    item: CollectionItemEntity,
    imageUrl: String?,
    currency: String,
    wearCount: Int,
    wornToday: Boolean,
    onClick: () -> Unit,
    onToggleWorn: () -> Unit,
    modifier: Modifier = Modifier,
    menu: List<MenuAction> = emptyList(),
) {
    LongPressMenuBox(
        title = item.nickname?.takeIf { it.isNotBlank() } ?: "${item.brand} ${item.model}",
        actions = menu,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
    ) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Box {
            WatchArt(item.brand, imageUrl, Modifier.fillMaxWidth().aspectRatio(1f), shape = RectangleShape)
            if (item.status == OwnershipStatus.OWNED) {
                FilledIconToggleButton(
                    checked = wornToday,
                    onCheckedChange = { onToggleWorn() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                ) {
                    Icon(if (wornToday) Icons.Outlined.CheckCircle else Icons.Outlined.Watch, if (wornToday) "Worn today" else "Mark as worn today")
                }
            }
        }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
}
