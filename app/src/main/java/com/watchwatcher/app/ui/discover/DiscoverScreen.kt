package com.watchwatcher.app.ui.discover

import com.watchwatcher.app.ui.share.Sharing
import com.watchwatcher.app.ui.share.LocalSharing
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import com.watchwatcher.app.ui.common.MenuAction
import com.watchwatcher.app.ui.common.LongPressMenuBox
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.watchwatcher.app.data.catalog.SearchOptions
import com.watchwatcher.app.data.catalog.SearchSuggestion
import com.watchwatcher.app.data.catalog.SizeRange
import com.watchwatcher.app.data.catalog.SuggestionKind
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.settings.AppSettings
import com.watchwatcher.app.data.specs.Manufacturers
import com.watchwatcher.app.ui.common.BrandMark
import com.watchwatcher.app.ui.common.ContentCard
import com.watchwatcher.app.ui.common.EmptyState
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.SectionHeader
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.YourDealerBadge
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.openUrl
import com.watchwatcher.app.ui.common.pageWashBrush
import com.watchwatcher.app.ui.detail.Section
import kotlinx.coroutines.launch
import com.watchwatcher.app.ui.common.LocalTabInView

@Composable
fun DiscoverScreen(
    initialQuery: String,
    pickForTracking: Boolean,
    pickForWanted: Boolean,
    onPicked: () -> Unit,
    focusSearch: Boolean,
    onOpenWatch: (String) -> Unit,
    onOpenTracker: (Long) -> Unit,
    onAddCustom: (String) -> Unit,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
    onEditItem: (Long) -> Unit = {},
    onCompare: (String) -> Unit = {},
    // Goes up each time the search box is asked for again (the Collection tab's "Search", Ctrl + K).
    focusRequest: Int = 0,
) {
    val container = appContainer()
    val vm: DiscoverViewModel = viewModel { DiscoverViewModel(container, initialQuery) }
    val sharing = LocalSharing.current
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val textState = rememberTextFieldState(initialQuery)
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { snapshotFlow { textState.text.toString() }.collect { vm.setQuery(it) } }
    // Open the keyboard only the first time: not again when coming back from a watch page or
    // after rotating, which would cover the results the person was looking at.
    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    var answeredRequest by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(focusSearch, focusRequest) {
        if ((focusSearch && !focusedOnce) || focusRequest > answeredRequest) {
            focusedOnce = true
            answeredRequest = focusRequest
            runCatching { focus.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        // Messages show in their own coroutine: a snackbar stays up for seconds, and waiting for it
        // would hold back the next event, such as opening a price tracker.
        vm.events.collect { e ->
            when (e) {
                is DiscoverEvent.Message -> launch { snackbar.showSnackbar(e.text) }
                is DiscoverEvent.OpenTracker -> onOpenTracker(e.id)
                is DiscoverEvent.AddedToWanted -> if (pickForWanted) onPicked() else launch { snackbar.showSnackbar("Added ${e.name} to Wanted") }
                is DiscoverEvent.AddedToCollection -> launch {
                    val r = snackbar.showSnackbar("Added ${e.name} to your collection", actionLabel = "Add details", duration = SnackbarDuration.Long)
                    if (r == SnackbarResult.ActionPerformed) onEditItem(e.itemId)
                }
            }
        }
    }

    val menuFor: (CatalogWatchEntity) -> List<MenuAction> = { w -> watchMenu(w, state, vm, onOpenWatch, onCompare, sharing) }

    val pullState = rememberPullToRefreshState()
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        // Pull down to update the watch database.
        PullToRefreshBox(
            isRefreshing = state.search.syncing,
            onRefresh = vm::refresh,
            state = pullState,
            modifier = Modifier.fillMaxSize(),
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = state.search.syncing,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()),
                )
            },
        ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 168.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().background(pageWashBrush()),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(
                                when {
                                    pickForTracking -> "Pick a watch to track"
                                    pickForWanted -> "Add to Wanted"
                                    else -> "Search"
                                },
                                style = MaterialTheme.typography.displaySmallEmphasized,
                            )
                            Text(
                                "Find any model by brand, collection, reference or nickname",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!pickForTracking && !pickForWanted) {
                            IconButton(onClick = { sharing?.scan() }) { Icon(Icons.Outlined.QrCodeScanner, "Scan a QR code") }
                        }
                        IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                    }
                    // A plain text field styled as a search bar. Material's collapsed SearchBar turns the
                    // on-screen keyboard off (it expects an expanded search view to take the typing), so
                    // on a phone it could be focused but never typed into.
                    Surface(shape = SearchBarDefaults.inputFieldShape, color = SearchBarDefaults.colors().containerColor) {
                        TextField(
                            state = textState,
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            placeholder = { Text("e.g. Submariner, 126610LN or Pepsi") },
                            leadingIcon = { Box(Modifier.offset(x = 4.dp)) { Icon(Icons.Outlined.Search, null) } },
                            trailingIcon = {
                                Box(Modifier.offset(x = (-4).dp)) {
                                    if (textState.text.isNotEmpty()) {
                                        IconButton(onClick = { textState.setTextAndPlaceCursorAtEnd("") }) { Icon(Icons.Outlined.Close, "Clear search") }
                                    } else {
                                        IconButton(onClick = onImport) { Icon(Icons.Outlined.AddLink, "Import from a link") }
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onKeyboardAction = {
                                vm.setQuery(textState.text.toString())
                                keyboard?.hide()
                            },
                            lineLimits = TextFieldLineLimits.SingleLine,
                            shape = SearchBarDefaults.inputFieldShape,
                            colors = SearchBarDefaults.inputFieldColors().copy(
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                            ),
                            contentPadding = TextFieldDefaults.contentPaddingWithoutLabel(),
                        )
                    }
                    if (state.search.suggestions.isNotEmpty()) {
                        SuggestionRow(state.search.suggestions) { suggestion ->
                            when (suggestion.kind) {
                                SuggestionKind.BRAND -> { vm.setBrand(suggestion.brand); textState.setTextAndPlaceCursorAtEnd("") }
                                SuggestionKind.COLLECTION -> { vm.setBrand(suggestion.brand); textState.setTextAndPlaceCursorAtEnd(suggestion.query) }
                                SuggestionKind.NICKNAME -> textState.setTextAndPlaceCursorAtEnd(suggestion.query)
                            }
                        }
                    }
                    FilterRow(state, vm)
                    if (state.search.searching) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            if (state.browsing) {
                browseContent(state, vm, onOpenWatch, onImport, menuFor)
            } else {
                if (state.search.results.isEmpty() && !state.search.searching) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                        EmptyState(
                            Icons.Outlined.SearchOff,
                            "No matches in your watch database",
                            state.manufacturer?.let { "Search ${it.brand}'s own website below, then share the product page to Watch-Watcher to add it with official specs." }
                                ?: "Try a reference number or fewer filters, update the database, or add it from the manufacturer's page.",
                        )
                    }
                } else {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "count") {
                        Text(if (state.search.results.size == 1) "1 watch" else "${state.search.results.size} watches", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(state.search.results, key = { it.id }) { watch ->
                    CatalogCard(
                        watch,
                        actionLabel = when {
                            pickForTracking -> "Track"
                            pickForWanted -> "Add to Wanted"
                            else -> null
                        },
                        menu = if (pickForTracking || pickForWanted) emptyList() else menuFor(watch),
                    ) {
                        when {
                            pickForTracking -> vm.track(watch)
                            pickForWanted -> vm.addToWanted(watch)
                            else -> onOpenWatch(watch.id)
                        }
                    }
                }
                if (state.search.query.isNotBlank() || state.manufacturer != null) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "web") {
                        WebSection(state, onAddCustom = { onAddCustom(state.search.query) }, onImport = onImport, onOpenUrl = { context.openUrl(it) })
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SuggestionRow(suggestions: List<SearchSuggestion>, onPick: (SearchSuggestion) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(suggestions, key = { it.kind.name + it.label }) { s ->
            SuggestionChip(
                onClick = { onPick(s) },
                label = { Text(s.label, maxLines = 1) },
                icon = {
                    Icon(
                        when (s.kind) {
                            SuggestionKind.BRAND -> Icons.Outlined.Verified
                            SuggestionKind.COLLECTION -> Icons.Outlined.Category
                            SuggestionKind.NICKNAME -> Icons.Outlined.Tag
                        },
                        null,
                        Modifier.size(SuggestionChipDefaults.IconSize),
                    )
                },
            )
        }
    }
}

@Composable
private fun FilterRow(state: DiscoverUiState, vm: DiscoverViewModel) {
    val s = state.search
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        s.brand?.let { b ->
            item(key = "brand") {
                FilterChip(
                    selected = true,
                    onClick = { vm.setBrand(null) },
                    label = { Text(b) },
                    trailingIcon = { Icon(Icons.Outlined.Close, "Clear brand", Modifier.size(FilterChipDefaults.IconSize)) },
                )
            }
        }
        item(key = "size") { MenuFilterChip("Size", s.size?.label, SizeRange.entries, { it.label }) { vm.setSize(it) } }
        item(key = "movement") { MenuFilterChip("Movement", s.movementType, SearchOptions.MOVEMENTS, { it }) { vm.setMovement(it) } }
        item(key = "material") { MenuFilterChip("Material", s.material, SearchOptions.MATERIALS, { it }) { vm.setMaterial(it) } }
        item(key = "feature") { MenuFilterChip("Features", s.feature, SearchOptions.FEATURES, { if (it == "Diver") "Diver (200 m+)" else it }) { vm.setFeature(it) } }
        if (s.filtering) item(key = "clear") { TextButton(onClick = vm::clearFilters) { Text("Clear filters") } }
    }
}

/** A filter chip that opens a menu of options; picking the selected option again clears it. */
@Composable
private fun <T> MenuFilterChip(title: String, selectedLabel: String?, options: List<T>, label: (T) -> String, onSelect: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selectedLabel != null,
            onClick = { open = true },
            label = { Text(selectedLabel ?: title) },
            trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(FilterChipDefaults.IconSize)) },
        )
        DropdownMenu(expanded = open && LocalTabInView.current, onDismissRequest = { open = false }) {
            if (selectedLabel != null) {
                DropdownMenuItem(text = { Text("Any ${title.lowercase()}") }, onClick = { open = false; onSelect(null) })
            }
            options.forEach { option ->
                val text = label(option)
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { open = false; onSelect(if (text == selectedLabel) null else option) },
                    trailingIcon = { if (text == selectedLabel) Icon(Icons.Outlined.Check, null) },
                )
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.browseContent(
    state: DiscoverUiState,
    vm: DiscoverViewModel,
    onOpenWatch: (String) -> Unit,
    onImport: () -> Unit,
    menuFor: (CatalogWatchEntity) -> List<MenuAction>,
) {
    item(span = { GridItemSpan(maxLineSpan) }, key = "db") {
        ContentCard(container = MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.CloudSync, null, Modifier.size(32.dp))
                Column(Modifier.weight(1f)) {
                    Text("Watch database · ${state.catalogCount} references", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text("Last updated ${Fmt.relative(state.lastSync)}. New releases and corrections sync automatically.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { vm.syncCatalog() }, enabled = !state.search.syncing, shapes = ButtonDefaults.shapes()) { Text("Update now") }
                OutlinedButton(onClick = onImport, shapes = ButtonDefaults.shapes()) { Text("Import from a link") }
                if (state.search.syncing) LoadingIndicator(Modifier.size(36.dp))
            }
        }
    }
    if (state.releases.isNotEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "releases-h") { SectionHeader("New releases", Modifier.padding(horizontal = 0.dp)) }
        item(span = { GridItemSpan(maxLineSpan) }, key = "releases") { ReferenceCarousel(state.releases, onOpenWatch, menuFor, badge = "New") }
    }
    if (state.recent.isNotEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "recent-h") { SectionHeader("Featured references", Modifier.padding(horizontal = 0.dp)) }
        item(span = { GridItemSpan(maxLineSpan) }, key = "recent") { ReferenceCarousel(state.recent, onOpenWatch, menuFor) }
    }
    item(span = { GridItemSpan(maxLineSpan) }, key = "brands-h") { SectionHeader("Browse by brand", Modifier.padding(horizontal = 0.dp)) }
    items(state.brands, key = { "brand-$it" }) { brand ->
        Surface(onClick = { vm.setBrand(brand) }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BrandMark(brand, Modifier.size(44.dp))
                Text(brand, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ReferenceCarousel(
    watches: List<CatalogWatchEntity>,
    onOpenWatch: (String) -> Unit,
    menuFor: (CatalogWatchEntity) -> List<MenuAction>,
    badge: String? = null,
) {
    val carousel = rememberCarouselState { watches.size }
    HorizontalMultiBrowseCarousel(
        state = carousel,
        preferredItemWidth = 220.dp,
        itemSpacing = 8.dp,
        modifier = Modifier.fillMaxWidth().height(240.dp),
    ) { index ->
        val w = watches[index]
        LongPressMenuBox(
            title = "${w.brand} ${w.model}",
            actions = menuFor(w),
            onClick = { onOpenWatch(w.id) },
            modifier = Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.extraLarge),
        ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    WatchArt(w.brand, w.imageUrl, Modifier.fillMaxSize(), shape = MaterialTheme.shapes.extraLarge)
                    if (badge != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                        ) { Text(badge, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) }
                    }
                }
                Column(Modifier.padding(12.dp)) {
                    Text(w.brand.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    Text(w.model, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        }
    }
}

/** What a long press on a watch from the database offers. */
private fun watchMenu(
    w: CatalogWatchEntity,
    state: DiscoverUiState,
    vm: DiscoverViewModel,
    onOpenWatch: (String) -> Unit,
    onCompare: (String) -> Unit,
    sharing: Sharing?,
): List<MenuAction> = listOf(
    MenuAction("View details", Icons.Outlined.Visibility) { onOpenWatch(w.id) },
    if (w.id in state.owned) MenuAction("In your collection", Icons.Outlined.CheckCircle, enabled = false) {}
    else MenuAction("Add to my collection", Icons.Outlined.Watch) { vm.addToCollection(w) },
    if (w.id in state.wanted) MenuAction("On your Wanted list", Icons.Outlined.Favorite, enabled = false) {}
    else MenuAction("Add to Wanted", Icons.Outlined.FavoriteBorder) { vm.addToWanted(w) },
    MenuAction("Track its price", Icons.Outlined.NotificationsActive) { vm.track(w) },
    MenuAction("Compare", Icons.AutoMirrored.Outlined.CompareArrows) { onCompare("catalog:${w.id}") },
    MenuAction("Share", Icons.Outlined.Share) { sharing?.watch(catalogId = w.id) },
    MenuAction("Show QR code", Icons.Outlined.QrCode2) { sharing?.qr(catalogId = w.id) },
)

@Composable
fun CatalogCard(watch: CatalogWatchEntity, actionLabel: String? = null, menu: List<MenuAction> = emptyList(), onClick: () -> Unit) {
    if (menu.isEmpty()) {
        Card(onClick = onClick, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            CatalogCardContent(watch, actionLabel)
        }
    } else {
        LongPressMenuBox(title = "${watch.brand} ${watch.model}", actions = menu, onClick = onClick, shape = MaterialTheme.shapes.large) {
            Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                CatalogCardContent(watch, actionLabel)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CatalogCardContent(watch: CatalogWatchEntity, actionLabel: String?) {
    run {
        WatchArt(watch.brand, watch.imageUrl, Modifier.fillMaxWidth().aspectRatio(1.1f).padding(8.dp), shape = MaterialTheme.shapes.medium)
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(watch.brand.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            Text(watch.model, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(watch.reference, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            val facts = listOfNotNull(Fmt.mm(watch.caseDiameterMm), watch.movementType, watch.waterResistanceM?.let { "$it m" }).joinToString(" · ")
            if (facts.isNotBlank()) Text(facts, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            actionLabel?.let { Text(it, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

@Composable
private fun WebSection(state: DiscoverUiState, onAddCustom: () -> Unit, onImport: () -> Unit, onOpenUrl: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        when (val web = state.search.web) {
            Section.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(Modifier.size(32.dp)); Spacer(Modifier.width(8.dp)); Text("Checking your shops…")
            }
            is Section.Ready -> if (web.data.isNotEmpty()) {
                val settings by appContainer().settings.settings.collectAsStateWithLifecycle(AppSettings())
                val brand = remember(state.search.query) { Manufacturers.detect(state.search.query)?.brand.orEmpty() }
                SectionHeader("At authorized dealers", Modifier.padding(horizontal = 0.dp))
                web.data.forEach { offer ->
                    Surface(onClick = { onOpenUrl(offer.url) }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            offer.imageUrl?.let {
                                AsyncImage(it, null, Modifier.size(56.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(offer.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(offer.seller ?: offer.sourceName, Money.format(offer.price, offer.currency), offer.condition).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (settings.isYourDealer(offer.seller, offer.url, brand)) YourDealerBadge(Modifier.padding(top = 4.dp))
                            }
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
                        }
                    }
                }
            }
            else -> Unit
        }
        state.manufacturer?.let { m ->
            ContentCard(container = MaterialTheme.colorScheme.secondaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.TravelExplore, null)
                    Column(Modifier.weight(1f)) {
                        Text("Search ${m.brand}'s website", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Find the exact model on ${m.domain.removePrefix("www.")}, then share the page to Watch-Watcher to add it with official specs.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val terms = state.search.query.ifBlank { listOfNotNull(state.search.feature, state.search.material).joinToString(" ").ifBlank { "watches" } }
                        onOpenUrl("https://www.google.com/search?q=" + com.watchwatcher.app.data.net.Urls.encode("site:${m.domain.removePrefix("www.")} $terms"))
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Search ${m.domain.removePrefix("www.")}")
                }
            }
        }
        if (state.search.query.isNotBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onAddCustom, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.EditNote, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add \"${state.search.query.take(24)}\" yourself")
            }
            OutlinedButton(onClick = onImport, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.AddLink, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Import manufacturer page")
            }
        }
    }
}
