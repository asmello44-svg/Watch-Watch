package com.watchwatcher.app.ui.compare

import com.watchwatcher.app.ui.share.ShareTarget
import com.watchwatcher.app.ui.share.LocalSharing
import androidx.compose.material.icons.outlined.Share
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.readableWidth
import com.watchwatcher.app.ui.common.LocalTabInView

/** Two watches side by side, with the better water resistance, power reserve and price marked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareScreen(
    first: String,
    second: String,
    onBack: () -> Unit,
    onOpenWatch: (key: String) -> Unit,
) {
    val container = appContainer()
    val vm: CompareViewModel = viewModel { CompareViewModel(container, first, second) }
    val sharing = LocalSharing.current
    val state by vm.state.collectAsStateWithLifecycle()
    val picker by vm.picker.collectAsStateWithLifecycle()
    // Which side the picker fills: 0 or 1, or -1 when it's closed.
    var picking by rememberSaveable { mutableIntStateOf(-1) }
    var autoOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.loading) {
        if (!state.loading && !autoOpened) {
            autoOpened = true
            picking = when {
                state.left == null -> 0
                state.right == null -> 1
                else -> -1
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Compare") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (state.left != null && state.right != null) {
                        val (left, right) = state.left?.key.orEmpty() to state.right?.key.orEmpty()
                        IconButton(onClick = { sharing?.open(ShareTarget.Versus(left, right)) }) { Icon(Icons.Outlined.Share, "Ask friends which one") }
                        IconButton(onClick = vm::swap) { Icon(Icons.Outlined.SwapHoriz, "Swap sides") }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.readableWidth(900.dp).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(state.left, state.right).forEachIndexed { side, watch ->
                            Side(watch, Modifier.weight(1f), onChange = { picking = side }, onOpen = { watch?.let { onOpenWatch(it.key) } })
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                if (state.left != null && state.right != null) {
                    items(state.rows, key = { it.label }) { row -> RowView(row) }
                    item {
                        Text(
                            "Marked: more water resistance, a longer power reserve or a lower price.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            }
        }
    }

    if (picking >= 0 && LocalTabInView.current) {
        ModalBottomSheet(onDismissRequest = { picking = -1; vm.setQuery("") }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(if (picking == 0) "First watch" else "Second watch", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = vm.queryText,
                    onValueChange = vm::setQuery,
                    placeholder = { Text("Search brand, model or reference") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                if (vm.queryText.isBlank()) {
                    Text("Your watches", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
                    items(picker.options, key = { it.key }) { o ->
                        ListItem(
                            headlineContent = { Text(o.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(listOfNotNull(o.reference.ifBlank { null }, o.note).joinToString(" · "), maxLines = 1) },
                            leadingContent = { WatchArt(o.brand, o.imageUrl, Modifier.size(48.dp)) },
                            modifier = Modifier.clickable {
                                vm.pick(picking, o.key)
                                picking = -1
                            },
                        )
                    }
                    if (picker.options.isEmpty()) {
                        item {
                            Text(
                                if (picker.query.isBlank()) "Search for a watch to compare." else "No watches match “${picker.query}”.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Side(watch: CompareWatch?, modifier: Modifier, onChange: () -> Unit, onOpen: () -> Unit) {
    if (watch == null) {
        OutlinedCard(modifier.aspectRatio(0.8f).clickable(onClick = onChange)) {
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Add, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                Text("Choose a watch", style = MaterialTheme.typography.titleSmall)
            }
        }
        return
    }
    Column(modifier) {
        WatchArt(watch.brand, watch.imageUrl, Modifier.fillMaxWidth().aspectRatio(1f).clickable(onClick = onOpen))
        Spacer(Modifier.height(8.dp))
        Text(watch.brand, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        Text(watch.model, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        TextButton(onClick = onChange, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Change") }
    }
}

@Composable
private fun RowView(row: CompareRow) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(row.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(row.left, row.right).forEachIndexed { side, value ->
                val best = row.better == side
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        value ?: "—",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (best) FontWeight.SemiBold else null,
                        color = if (best) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (best) {
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.CheckCircle, "Better", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
    HorizontalDivider()
}
