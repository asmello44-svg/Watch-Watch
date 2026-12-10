package com.watchwatch.app.ui.discover

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchwatch.app.data.db.CatalogWatchEntity
import com.watchwatch.app.ui.common.BrandMark
import com.watchwatch.app.ui.common.ContentCard
import com.watchwatch.app.ui.common.EmptyState
import com.watchwatch.app.ui.common.Fmt
import com.watchwatch.app.ui.common.SectionHeader
import com.watchwatch.app.ui.common.WatchArt
import com.watchwatch.app.ui.common.appContainer
import com.watchwatch.app.ui.common.openUrl
import com.watchwatch.app.ui.detail.Section

private val MOVEMENTS = listOf("Automatic", "Manual", "Quartz", "Spring Drive", "Solar quartz")

@Composable
fun DiscoverScreen(
    initialQuery: String,
    pickForTracking: Boolean,
    focusSearch: Boolean,
    onOpenWatch: (String) -> Unit,
    onOpenTracker: (Long) -> Unit,
    onAddCustom: (String) -> Unit,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val container = appContainer()
    val vm: DiscoverViewModel = viewModel { DiscoverViewModel(container, initialQuery) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val textState = rememberTextFieldState(initialQuery)
    val searchBarState = rememberSearchBarState()
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { snapshotFlow { textState.text.toString() }.collect { vm.setQuery(it) } }
    LaunchedEffect(focusSearch) { if (focusSearch) runCatching { focus.requestFocus() } }
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is DiscoverEvent.Message -> snackbar.showSnackbar(e.text)
                is DiscoverEvent.OpenTracker -> onOpenTracker(e.id)
            }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 168.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (pickForTracking) "Pick a watch to track" else "Discover",
                            style = MaterialTheme.typography.displaySmallEmphasized,
                            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                        )
                        IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                    }
                    SearchBar(
                        state = searchBarState,
                        modifier = Modifier.fillMaxWidth(),
                        inputField = {
                            SearchBarDefaults.InputField(
                                textFieldState = textState,
                                searchBarState = searchBarState,
                                onSearch = { vm.setQuery(it) },
                                modifier = Modifier.focusRequester(focus),
                                placeholder = { Text("Brand, model or reference") },
                                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                                trailingIcon = {
                                    if (textState.text.isNotEmpty()) {
                                        IconButton(onClick = { textState.setTextAndPlaceCursorAtEnd("") }) { Icon(Icons.Outlined.Close, "Clear search") }
                                    } else {
                                        IconButton(onClick = onImport) { Icon(Icons.Outlined.AddLink, "Import from a link") }
                                    }
                                },
                            )
                        },
                    )
                    FilterRow(state, vm)
                    if (state.search.searching) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            if (state.browsing) {
                browseContent(state, vm, onOpenWatch, onImport)
            } else {
                if (state.search.results.isEmpty() && !state.search.searching) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                        EmptyState(
                            Icons.Outlined.SearchOff,
                            "No matches in your watch database",
                            "Try a reference number, update the database, or add it yourself from the manufacturer's page.",
                        )
                    }
                } else {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "count") {
                        Text("${state.search.results.size} watches", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(state.search.results, key = { it.id }) { watch ->
                    CatalogCard(watch, actionLabel = if (pickForTracking) "Track" else null) {
                        if (pickForTracking) vm.track(watch) else onOpenWatch(watch.id)
                    }
                }
                if (state.search.query.isNotBlank()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "web") {
                        WebSection(state, onAddCustom = { onAddCustom(state.search.query) }, onImport = onImport, onOpenUrl = { context.openUrl(it) })
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterRow(state: DiscoverUiState, vm: DiscoverViewModel) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(MOVEMENTS) { m ->
            FilterChip(
                selected = state.search.movementType == m,
                onClick = { vm.setMovement(if (state.search.movementType == m) null else m) },
                label = { Text(m) },
            )
        }
        state.search.brand?.let { b ->
            item {
                FilterChip(
                    selected = true,
                    onClick = { vm.setBrand(null) },
                    label = { Text(b) },
                    trailingIcon = { Icon(Icons.Outlined.Close, "Clear brand", Modifier.size(FilterChipDefaults.IconSize)) },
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
    if (state.recent.isNotEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "recent-h") { SectionHeader("Featured references", Modifier.padding(horizontal = 0.dp)) }
        item(span = { GridItemSpan(maxLineSpan) }, key = "recent") {
            val carousel = rememberCarouselState { state.recent.size }
            HorizontalMultiBrowseCarousel(
                state = carousel,
                preferredItemWidth = 220.dp,
                itemSpacing = 8.dp,
                modifier = Modifier.fillMaxWidth().height(240.dp),
            ) { index ->
                val w = state.recent[index]
                Surface(
                    onClick = { onOpenWatch(w.id) },
                    modifier = Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.extraLarge),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column {
                        WatchArt(w.brand, w.imageUrl, Modifier.fillMaxWidth().weight(1f), shape = MaterialTheme.shapes.extraLarge)
                        Column(Modifier.padding(12.dp)) {
                            Text(w.brand.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                            Text(w.model, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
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
fun CatalogCard(watch: CatalogWatchEntity, actionLabel: String? = null, onClick: () -> Unit) {
    Card(onClick = onClick, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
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
                LoadingIndicator(Modifier.size(32.dp)); Spacer(Modifier.width(8.dp)); Text("Searching the web…")
            }
            is Section.Ready -> if (web.data.isNotEmpty()) {
                SectionHeader("From Wikipedia", Modifier.padding(horizontal = 0.dp))
                web.data.forEach { hit ->
                    Surface(onClick = { onOpenUrl("https://en.wikipedia.org/wiki/" + com.watchwatch.app.data.net.Urls.encode(hit.title.replace(' ', '_'))) }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(hit.title, style = MaterialTheme.typography.titleSmall)
                                hit.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
                        }
                    }
                }
            }
            else -> Unit
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onAddCustom, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.EditNote, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add \"${state.search.query.take(24)}\" yourself")
            }
            OutlinedButton(onClick = onImport, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.AddLink, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Import manufacturer page")
            }
        }
    }
}
