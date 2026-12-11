package com.watchwatcher.app.ui.detail

import kotlinx.coroutines.flow.first
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.AnimatedVisibility
import com.watchwatcher.app.Features
import com.watchwatcher.app.ui.common.PhotoViewer
import androidx.compose.foundation.clickable
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.watchwatcher.app.data.collection.Provenance
import com.watchwatcher.app.ui.common.swipeBetweenPages
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Factory
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.watchwatcher.app.data.catalog.WatchSummary
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.net.PictureUrls
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.data.price.PriceRepository
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.reviews.ReviewRepository
import com.watchwatcher.app.data.specs.Manufacturers
import com.watchwatcher.app.data.video.VideoRepository
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import com.watchwatcher.app.ui.compare.CompareWatch
import com.watchwatcher.app.ui.collection.label
import com.watchwatcher.app.ui.common.ContentCard
import com.watchwatcher.app.ui.common.DealBadge
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.MessageCard
import com.watchwatcher.app.ui.common.ReputableBadge
import com.watchwatcher.app.ui.common.SpecRow
import com.watchwatcher.app.ui.common.StatTile
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.WhereToBuy
import com.watchwatcher.app.ui.common.YourDealerBadge
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.openUrl
import com.watchwatcher.app.ui.common.isProductPhoto
import com.watchwatcher.app.ui.common.shareText
import com.watchwatcher.app.ui.prices.PriceChart
import com.watchwatcher.app.ui.theme.WatchTheme
import kotlinx.coroutines.launch
import com.watchwatcher.app.ui.common.LocalTabInView

private val TABS = listOf("Overview", "Specs", "Prices", "Reviews", "Videos")

@Composable
fun WatchDetailScreen(
    catalogId: String?,
    itemId: Long,
    initialTab: Int,
    onBack: () -> Unit,
    onEdit: (itemId: Long) -> Unit,
    onOpenItem: (itemId: Long) -> Unit,
    onOpenTracker: (trackerId: Long) -> Unit,
    onCompare: (key: String) -> Unit = {},
) {
    val container = appContainer()
    val vm: WatchDetailViewModel = viewModel { WatchDetailViewModel(container, catalogId, itemId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, TABS.lastIndex)) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var photoOpen by rememberSaveable { mutableStateOf(false) }
    val pullState = rememberPullToRefreshState()
    // The page's lower part (its tabs and your watch's records) is built once the page has slid in:
    // building the whole page at once stalled the slide half-way. Coming back to the page, it's there.
    var settled by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (!settled) LaunchedEffect(lifecycle) {
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        settled = true
    }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is DetailEvent.Message -> scope.launch { snackbar.showSnackbar(e.text) }
                is DetailEvent.OpenTracker -> onOpenTracker(e.trackerId)
                is DetailEvent.Deleted -> onBack()
                is DetailEvent.AddedToCollection -> scope.launch {
                    val r = snackbar.showSnackbar(
                        if (e.status == OwnershipStatus.WISHLIST) "Added to Wanted · tracking prices" else "Added to your collection",
                        actionLabel = "Add details",
                    )
                    if (r == SnackbarResult.ActionPerformed) onEdit(e.itemId)
                }
            }
        }
    }
    LaunchedEffect(tab) {
        when (tab) {
            3 -> vm.loadReviews()
            4 -> vm.loadVideos()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(listOf(state.brand, state.model).filter { it.isNotBlank() }.joinToString(" "), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = {
                        val text = buildString {
                            append("${state.brand} ${state.model}")
                            if (state.reference.isNotBlank()) append(" (${state.reference})")
                            state.catalog?.manufacturerUrl?.let { append("\n$it") }
                        }
                        context.shareText(text)
                    }) { Icon(Icons.Outlined.Share, "Share") }
                    val compareKey = state.item?.let { CompareWatch.itemKey(it.id) } ?: state.catalog?.let { CompareWatch.catalogKey(it.id) }
                    if (compareKey != null) {
                        IconButton(onClick = { onCompare(compareKey) }) { Icon(Icons.AutoMirrored.Outlined.CompareArrows, "Compare with another watch") }
                    }
                    state.item?.let { item ->
                        IconButton(onClick = { onEdit(item.id) }) { Icon(Icons.Outlined.Edit, "Edit") }
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                            DropdownMenu(menu && LocalTabInView.current, { menu = false }) {
                                OwnershipStatus.entries.filter { it != item.status }.forEach { s ->
                                    DropdownMenuItem(text = { Text("Move to ${s.label()}") }, onClick = { menu = false; vm.setStatus(s) })
                                }
                                DropdownMenuItem(
                                    text = { Text("Delete") },
                                    leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                    onClick = { menu = false; confirmDelete = true },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (!state.loaded) {
            LoadingBlock(Modifier.padding(padding))
            return@Scaffold
        }
        if (state.catalog == null && state.item == null) {
            MessageCard("This watch is no longer in your database.", Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        // Pull down to check prices again and reload reviews and videos.
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = vm::refreshAll,
            state = pullState,
            modifier = Modifier.padding(padding).fillMaxSize(),
            indicator = { PullToRefreshDefaults.LoadingIndicator(state = pullState, isRefreshing = state.refreshing, modifier = Modifier.align(Alignment.TopCenter)) },
        ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val totalWidth = maxWidth
            val wide = totalWidth >= 840.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.width((totalWidth * 0.38f).coerceAtMost(460.dp)).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Hero(state) { photoOpen = true }
                        Actions(state, vm, onOpenItem)
                        state.item?.let { item ->
                            Later(settled) {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    OwnershipCard(state)
                                    OwnedExtras(state, vm) { onEdit(item.id) }
                                }
                            }
                        }
                    }
                    Later(settled, Modifier.weight(1f).fillMaxSize()) {
                        Column(Modifier.fillMaxSize()) {
                            Tabs(tab) { tab = it }
                            Column(Modifier.fillMaxSize().swipeTabs(tab) { tab = it }.verticalScroll(rememberScrollState()).padding(16.dp)) {
                                TabContent(tab, state, vm, onOpenTracker)
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Hero(state) { photoOpen = true }
                        Actions(state, vm, onOpenItem)
                    }
                    Later(settled) {
                        Column {
                            Tabs(tab) { tab = it }
                            Column(Modifier.swipeTabs(tab) { tab = it }.padding(16.dp)) {
                                if (tab == 0) state.item?.let { item ->
                                    OwnershipCard(state)
                                    Spacer(Modifier.size(16.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { OwnedExtras(state, vm) { onEdit(item.id) } }
                                    Spacer(Modifier.size(16.dp))
                                }
                                TabContent(tab, state, vm, onOpenTracker)
                            }
                        }
                    }
                }
            }
        }
        }
    }

    val photo = Features.shownPhoto(state.imageUrl)
    if (photoOpen && !photo.isNullOrBlank()) {
        PhotoViewer(photo, listOf(state.brand, state.model).filter { it.isNotBlank() }.joinToString(" ")) { photoOpen = false }
    }

    if (confirmDelete && LocalTabInView.current) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this watch?") },
            text = { Text("Its purchase details and wear history will be removed. Price trackers stay.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** [content] once the page has [settled], fading in. */
@Composable
private fun Later(settled: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(settled, modifier, enter = fadeIn(tween(180)), exit = ExitTransition.None) { content() }
}

/** How a watch page's tab content slides; a swipe's pull eases away on the same timing. */
private val TabSlide = tween<IntOffset>(240, easing = LinearOutSlowInEasing)

/** Swiping sideways over a tab's content opens the neighbouring tab. */
private fun Modifier.swipeTabs(tab: Int, onSelect: (Int) -> Unit) =
    swipeBetweenPages(
        canGo = { (tab + it) in TABS.indices },
        onGo = { onSelect(tab + it) },
        followThrough = tween(240, easing = LinearOutSlowInEasing),
    )

@Composable
private fun Tabs(selected: Int, onSelect: (Int) -> Unit) {
    PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 16.dp) {
        TABS.forEachIndexed { i, title ->
            Tab(selected = selected == i, onClick = { onSelect(i) }, text = { Text(title) })
        }
    }
}

@Composable
private fun Hero(state: DetailUiState, onOpenPhoto: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val hasPhoto = Features.photoAllowed(state.imageUrl)
        WatchArt(
            brand = state.brand,
            imageUrl = state.imageUrl,
            modifier = Modifier.fillMaxWidth().aspectRatio(1.25f).heightIn(max = 360.dp)
                .clip(MaterialTheme.shapes.extraLarge)
                .clickable(enabled = hasPhoto, onClickLabel = "Open photo", onClick = onOpenPhoto),
            shape = MaterialTheme.shapes.extraLarge,
            contentScale = ContentScale.Fit,
            pictureSizePx = PictureUrls.HERO_PX,
        )
        if (!hasPhoto && isProductPhoto(state.imageUrl)) {
            // The Play version leaves out other websites' photos: link to them instead.
            val context = LocalContext.current
            val page = state.catalog?.manufacturerUrl ?: Manufacturers.forBrand(state.brand)?.homepage
            val site = page?.let { runCatching { java.net.URI(it).host?.removePrefix("www.") }.getOrNull() }
            if (page != null && site != null) {
                TextButton(onClick = { context.openUrl(page) }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("See photos on $site")
                }
            }
        }
        Text(state.brand.uppercase(), style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
        Text(state.item?.nickname?.takeIf { it.isNotBlank() } ?: state.model, style = MaterialTheme.typography.headlineMediumEmphasized)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.reference.isNotBlank()) FactChip("Ref. ${state.reference}")
            state.catalog?.caseDiameterMm?.let { FactChip(Fmt.mm(it)!!) }
            state.catalog?.movementType?.let { FactChip(it) }
            state.catalog?.waterResistanceM?.let { FactChip("${it} m") }
            state.catalog?.year?.let { FactChip("Since $it") }
        }
    }
}

@Composable
private fun FactChip(text: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Actions(state: DetailUiState, vm: WatchDetailViewModel, onOpenItem: (Long) -> Unit) {
    val tracking = state.tracker != null
    val onWishlist = state.ownedCopies.any { it.status == OwnershipStatus.WISHLIST }
    // No fillMaxWidth here: ButtonGroup measures its overflow menu with the incoming min width,
    // which crashes when the buttons don't all fit (narrow phones, the detail pane on large screens).
    // Order matters on narrow screens: items that don't fit move into the overflow menu.
    ButtonGroup(overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(it) }) {
        if (state.item == null) {
            clickableItem(onClick = { vm.addToCollection(OwnershipStatus.OWNED) }, label = "Own it", icon = { Icon(Icons.Outlined.AddCircleOutline, null) })
        } else if (state.item.status == OwnershipStatus.OWNED) {
            toggleableItem(checked = state.wornToday, label = if (state.wornToday) "Worn today" else "Wear today", onCheckedChange = { vm.toggleWorn() }, icon = { Icon(if (state.wornToday) Icons.Outlined.CheckCircle else Icons.Outlined.Watch, null) })
        }
        clickableItem(
            onClick = { vm.trackPrice() },
            label = if (tracking) "Tracker" else "Track price",
            icon = { Icon(Icons.Outlined.NotificationsActive, null) },
        )
        if (state.item == null && !onWishlist) {
            clickableItem(onClick = { vm.addToCollection(OwnershipStatus.WISHLIST) }, label = "Wanted", icon = { Icon(Icons.Outlined.FavoriteBorder, null) })
        }
    }
    if (state.item == null && state.ownedCopies.isNotEmpty()) {
        val copy = state.ownedCopies.first()
        MessageCard(
            when (copy.status) {
                OwnershipStatus.OWNED -> "In your collection"
                OwnershipStatus.WISHLIST -> "On your Wanted list"
                OwnershipStatus.SOLD -> "You sold this watch"
            } + if (state.ownedCopies.size > 1) " (${state.ownedCopies.size}×)" else "",
            icon = Icons.Outlined.CheckCircle,
            actionLabel = "Open",
            onAction = { onOpenItem(copy.id) },
        )
    }
}

@Composable
private fun OwnershipCard(state: DetailUiState) {
    val item = state.item ?: return
    val ext = WatchTheme.extended
    ContentCard(container = MaterialTheme.colorScheme.surfaceContainer) {
        Text("Your watch", style = MaterialTheme.typography.titleMediumEmphasized)
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val value = item.estimatedValue
            StatTile("Paid", item.purchasePrice?.let { Money.format(it, state.currency) } ?: "—", Modifier.weight(1f), container = MaterialTheme.colorScheme.surfaceContainerHighest)
            val gain = if (value != null && item.purchasePrice != null) value - item.purchasePrice else null
            StatTile(
                "Market value",
                value?.let { Money.format(it, state.currency) } ?: "Track price",
                Modifier.weight(1f),
                supporting = gain?.let { (if (it >= 0) "+" else "−") + Money.format(kotlin.math.abs(it), state.currency) },
                supportingColor = if ((gain ?: 0.0) >= 0) ext.gain else ext.loss,
                container = MaterialTheme.colorScheme.primaryContainer,
            )
        }
        Spacer(Modifier.size(8.dp))
        SpecRow("Status", item.status.label())
        SpecRow("Purchased", item.purchaseDate?.let { Fmt.day(it) })
        SpecRow("From", listOfNotNull(item.purchasedFrom, item.purchaseChannel?.takeIf { it != item.purchasedFrom }).joinToString(" · ").ifBlank { null })
        SpecRow("Condition", item.condition)
        SpecRow("Box & papers", Provenance.setLabel(item.hasBox, item.hasPapers))
        SpecRow("Papers dated", item.papersDate?.let { Fmt.day(it) })
        SpecRow("Certification", item.certifications.joinToString(", ").ifBlank { null })
        SpecRow("Also included", item.extras.joinToString(", ").ifBlank { null })
        SpecRow("Serial", item.serialNumber)
        SpecRow("Last service", item.lastServiceDate?.let { Fmt.day(it) })
        SpecRow("Service interval", item.serviceIntervalYears?.let { "$it years" })
        SpecRow("Warranty until", item.warrantyUntil?.let { Fmt.day(it) })
        SpecRow("Days worn", state.wears.size.takeIf { it > 0 }?.toString())
        SpecRow("Last worn", state.wears.firstOrNull()?.let { java.time.LocalDate.ofEpochDay(it.day).toString() })
        item.notes?.takeIf { it.isNotBlank() }?.let {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Accuracy checks for a watch the user wears, and its receipts and warranty card. */
@Composable
private fun OwnedExtras(state: DetailUiState, vm: WatchDetailViewModel, onEdit: () -> Unit) {
    val item = state.item ?: return
    if (item.status == OwnershipStatus.OWNED) AccuracyCard(state, vm)
    if (item.status != OwnershipStatus.WISHLIST) DocumentsCard(state, vm, onEdit)
}

@Composable
private fun TabContent(tab: Int, state: DetailUiState, vm: WatchDetailViewModel, onOpenTracker: (Long) -> Unit) {
    // The height changes at once rather than animating, so the page doesn't jump.
    AnimatedContent(
        targetState = tab,
        transitionSpec = {
            // A short slide towards the tab being opened, so swiping and tapping the tabs feel the same.
            // It travels further than a swipe's pull (24 dp) and on the same curve, so after a swipe
            // both tabs keep moving the way the finger went.
            val towards = if (targetState > initialState) AnimatedContentTransitionScope.SlideDirection.Start else AnimatedContentTransitionScope.SlideDirection.End
            (slideIntoContainer(towards, TabSlide) { it / 8 } + fadeIn(tween(150, delayMillis = 60))) togetherWith
                (slideOutOfContainer(towards, TabSlide) { it / 8 } + fadeOut(tween(60))) using
                SizeTransform(clip = false) { _, _ -> snap() }
        },
        label = "tab",
    ) { t ->
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            when (t) {
                0 -> OverviewTab(state)
                1 -> SpecsTab(state, vm)
                2 -> PricesTab(state, vm, onOpenTracker)
                3 -> ReviewsTab(state, vm)
                else -> VideosTab(state, vm)
            }
        }
    }
}

// ---- Overview --------------------------------------------------------------------------------

@Composable
private fun OverviewTab(state: DetailUiState) {
    val context = LocalContext.current
    state.catalog?.description?.let {
        ContentCard { Text(it, style = MaterialTheme.typography.bodyLarge) }
    }
    state.catalog?.let { w ->
        WatchSummary.atAGlance(w)?.let { summary ->
            ContentCard {
                Text("At a glance", style = MaterialTheme.typography.titleMediumEmphasized)
                Spacer(Modifier.size(8.dp))
                Text(summary, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.size(8.dp))
                Text(
                    when (w.source) {
                        CatalogWatchEntity.SOURCE_USER -> "From the details you entered"
                        CatalogWatchEntity.SOURCE_MANUFACTURER -> "From the watch database and ${w.brand}'s website"
                        else -> "From the Watch-Watcher watch database"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Text("More watch databases", style = MaterialTheme.typography.titleMediumEmphasized)
    WatchSummary.databaseLinks(state.brand, state.model, state.reference).forEach { link ->
        LinkRow(link.name, link.description) { context.openUrl(link.url) }
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
        }
    }
}

// ---- Specs -----------------------------------------------------------------------------------

@Composable
private fun SpecsTab(state: DetailUiState, vm: WatchDetailViewModel) {
    val context = LocalContext.current
    val w = state.catalog
    var showPaste by rememberSaveable { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val manufacturer = Manufacturers.forBrand(state.brand)

    ContentCard(container = MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Factory, null)
            Column(Modifier.weight(1f)) {
                Text("Manufacturer data", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        w?.specsFetchedAt != null -> "Updated from ${manufacturer?.domain ?: "the official site"} ${Fmt.relative(w.specsFetchedAt)}"
                        manufacturer != null -> "Pull the latest specs straight from ${manufacturer.domain}"
                        else -> "Paste the official product page to import its specs"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.online.specs is SpecsRefresh.Loading) LoadingIndicator(Modifier.size(40.dp))
        }
        Spacer(Modifier.size(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (manufacturer != null) {
                Button(onClick = { vm.refreshSpecs() }, enabled = state.online.specs !is SpecsRefresh.Loading, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Refresh specs")
                }
            }
            OutlinedButton(onClick = { showPaste = true }, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.Link, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Use a page link")
            }
            (w?.manufacturerUrl ?: manufacturer?.homepage)?.let { url ->
                TextButton(onClick = { context.openUrl(url) }) { Text("Official site") }
            }
        }
        when (val s = state.online.specs) {
            is SpecsRefresh.Done -> Text("Imported ${s.fieldsFound} specifications.", style = MaterialTheme.typography.bodySmall)
            is SpecsRefresh.NotFound -> {
                Text(s.reason, style = MaterialTheme.typography.bodySmall)
                s.manualSearchUrl?.let { url ->
                    TextButton(onClick = { context.openUrl(url) }) { Text("Find the page, then share it to Watch-Watcher") }
                }
            }
            else -> Unit
        }
    }

    ContentCard {
        SpecRow("Brand", state.brand)
        SpecRow("Model", state.model)
        SpecRow("Collection", w?.family)
        SpecRow("Reference", state.reference)
        SpecRow("Introduced", w?.year?.toString())
        SpecRow("Case diameter", Fmt.mm(w?.caseDiameterMm))
        SpecRow("Thickness", Fmt.mm(w?.caseThicknessMm))
        SpecRow("Lug width", w?.lugWidthMm?.let { "$it mm" })
        SpecRow("Case material", w?.caseMaterial)
        SpecRow("Dial", w?.dialColor)
        SpecRow("Crystal", w?.crystal)
        SpecRow("Water resistance", Fmt.waterResistance(w?.waterResistanceM))
        SpecRow("Movement", w?.movement)
        SpecRow("Winding", w?.movementType)
        SpecRow("Power reserve", Fmt.hours(w?.powerReserveHours))
        SpecRow("Frequency", Fmt.vph(w?.frequencyVph))
        SpecRow("Bracelet / strap", w?.bracelet)
        SpecRow("Functions", w?.complications?.takeIf { it.isNotEmpty() }?.joinToString(", "))
        SpecRow("Retail price", w?.msrp?.let { Money.format(it, w.msrpCurrency ?: state.currency) })
        if (w == null) Text("Link this watch to its manufacturer page to fill in the full specification sheet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    val extra = w?.extraSpecs.orEmpty()
    if (extra.isNotEmpty()) {
        ContentCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("All manufacturer specs (${extra.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Hide" else "Show") }
            }
            if (showAll) extra.forEach { (k, v) -> SpecRow(k, v) }
        }
    }

    if (showPaste && LocalTabInView.current) {
        var url by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("Import from a product page") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Paste the watch's page on the manufacturer's website. Specs, images and list price are read from the page's structured data.")
                    OutlinedTextField(url, { url = it }, label = { Text("https://…") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = url.startsWith("http"), onClick = { showPaste = false; vm.importSpecsFrom(url) }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { showPaste = false }) { Text("Cancel") } },
        )
    }
}

// ---- Prices ----------------------------------------------------------------------------------

@Composable
private fun PricesTab(state: DetailUiState, vm: WatchDetailViewModel, onOpenTracker: (Long) -> Unit) {
    val context = LocalContext.current
    val tracker = state.tracker
    if (tracker == null) {
        ContentCard(container = MaterialTheme.colorScheme.primaryContainer) {
            Text("Get alerted when it goes on sale", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                "Watch-Watcher checks the brand boutique, your dealer and other reputable shops in the background and sends a notification when the price drops, a sale starts or your target is hit. Marketplaces are never used.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.size(8.dp))
            Button(onClick = { vm.trackPrice() }, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Track this watch")
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Best price", tracker.lastBestPrice?.let { Money.format(it, tracker.currency) } ?: "—", Modifier.weight(1f), supporting = tracker.lastBestSource, container = MaterialTheme.colorScheme.primaryContainer)
            StatTile("Market median", tracker.lastMedianPrice?.let { Money.format(it, tracker.currency) } ?: "—", Modifier.weight(1f), supporting = "${state.offers.size} offers")
        }
        ContentCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Price history", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (state.online.pricesRefreshing) LoadingIndicator(Modifier.size(32.dp)) else
                    IconButton(onClick = { vm.refreshPrices() }) { Icon(Icons.Outlined.Refresh, "Check prices now") }
            }
            PriceChart(state.history, tracker.currency)
            Text("Checked ${Fmt.relative(tracker.lastCheckedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        tracker.lastError?.let { MessageCard(it) }
        state.offers.take(8).forEach { OfferRow(it, yourDealer = Shops.isPreferredOffer(it.seller, it.url, state.brand, state.dealer)) }
        FilledTonalButton(onClick = { onOpenTracker(tracker.id) }, shapes = ButtonDefaults.shapes()) { Text("Alerts, target price & all offers") }
    }
    WhereToBuy(state.brand, state.model, state.reference)
}

@Composable
fun OfferRow(offer: PriceOfferEntity, modifier: Modifier = Modifier, yourDealer: Boolean = false) {
    val context = LocalContext.current
    Surface(onClick = { context.openUrl(offer.url) }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(offer.seller ?: offer.sourceName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(offer.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (yourDealer) YourDealerBadge()
                    if (offer.reputable) ReputableBadge(offer.reputationNote?.take(32))
                    offer.condition?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Money.format(offer.price, offer.currency), style = MaterialTheme.typography.titleMediumEmphasized)
                offer.discountPercent?.let { pct ->
                    DealBadge("−$pct%")
                    Text(Money.format(offer.originalPrice ?: 0.0, offer.currency), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                }
            }
        }
    }
}

// ---- Reviews ---------------------------------------------------------------------------------

@Composable
private fun ReviewsTab(state: DetailUiState, vm: WatchDetailViewModel) {
    val context = LocalContext.current
    Text(
        "From ${ReviewRepository.PUBLICATIONS.take(7).joinToString { it.name }} and more.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    when (val r = state.online.reviews) {
        Section.Idle, Section.Loading -> LoadingBlock(label = "Searching the watch press…")
        is Section.Failed -> MessageCard("Couldn't load reviews: ${r.message}", actionLabel = "Retry", onAction = { vm.loadReviews(force = true) })
        is Section.Ready -> {
            if (r.data.isEmpty()) MessageCard("No reviews found from our trusted publications yet.", icon = Icons.Outlined.RateReview)
            r.data.forEach { review ->
                Surface(onClick = { context.openUrl(review.url) }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(review.publication.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(review.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            review.excerpt?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            review.publishedAt?.let { Text(Fmt.date(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        Features.shownPhoto(review.imageUrl)?.let {
                            AsyncImage(it, null, Modifier.size(84.dp).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
        }
    }
    TextButton(onClick = { context.openUrl("https://www.google.com/search?q=" + com.watchwatcher.app.data.net.Urls.encode("\"${state.brand} ${state.model}\" review")) }) {
        Text("More reviews on the web")
    }
}

// ---- Videos ----------------------------------------------------------------------------------

@Composable
private fun VideosTab(state: DetailUiState, vm: WatchDetailViewModel) {
    val context = LocalContext.current
    if (!state.hasYoutubeKey) {
        ContentCard(container = MaterialTheme.colorScheme.tertiaryContainer) {
            Text("Video reviews on YouTube", style = MaterialTheme.typography.titleMediumEmphasized)
            Text("Open YouTube for hands-on reviews. Add a YouTube Data API key in Settings to browse videos right here.", style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        when (val v = state.online.videos) {
            Section.Idle, Section.Loading -> LoadingBlock(label = "Finding video reviews…")
            is Section.Failed -> MessageCard("Couldn't load videos: ${v.message}", actionLabel = "Retry", onAction = { vm.loadVideos(force = true) })
            is Section.Ready -> v.data.forEach { video ->
                Surface(onClick = { context.openUrl(video.watchUrl) }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(160.dp).aspectRatio(16f / 9f), contentAlignment = Alignment.Center) {
                            AsyncImage(video.thumbnailUrl, null, Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop)
                            Icon(Icons.Outlined.PlayCircle, "Play", Modifier.size(40.dp), tint = androidx.compose.ui.graphics.Color.White)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(video.channel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (video.trustedChannel) ReputableBadge("Trusted channel")
                        }
                    }
                }
            }
        }
    }
    Button(onClick = { context.openUrl(VideoRepository.reviewSearchUrl(state.brand, state.model)) }, shapes = ButtonDefaults.shapes()) {
        Icon(Icons.Outlined.PlayCircle, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Search YouTube reviews")
    }
    Text("From respected channels", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VideoRepository.channelSearches(state.brand, state.model).forEach { ch ->
            AssistChip(
                onClick = { context.openUrl(ch.url) },
                label = { Text(ch.channel) },
                leadingIcon = { Icon(Icons.Outlined.PlayCircle, null, Modifier.size(18.dp)) },
            )
        }
    }
}
