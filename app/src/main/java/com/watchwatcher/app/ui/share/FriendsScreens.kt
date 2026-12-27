package com.watchwatcher.app.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.share.Friend
import com.watchwatcher.app.data.share.InCommon
import com.watchwatcher.app.data.share.ListedWatch
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.ConnectedChoice
import com.watchwatcher.app.ui.common.ContentCard
import com.watchwatcher.app.ui.common.EmptyState
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.LocalTabInView
import com.watchwatcher.app.ui.common.LongPressMenuBox
import com.watchwatcher.app.ui.common.MenuAction
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.readableWidth
import com.watchwatcher.app.ui.common.shareText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FriendRow(val friend: Friend, val inCommon: Int)

class FriendsViewModel(c: AppContainer) : ViewModel() {
    /** Null while loading. */
    val friends: StateFlow<List<FriendRow>?> = combine(c.friends.friends, c.collection.items) { friends, _ ->
        val mine = c.friends.myList()
        friends.map { f -> FriendRow(f, InCommon.of(mine, f.list).total) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Friends' watches. Lists travel as messages or QR codes, so there are no accounts to make. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FriendsScreen(onBack: () -> Unit, onOpenFriend: (Long) -> Unit) {
    val container = appContainer()
    val vm: FriendsViewModel = viewModel { FriendsViewModel(container) }
    val friends by vm.friends.collectAsStateWithLifecycle()
    val sharing = LocalSharing.current
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun paste() = scope.launch {
        val text = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (sharing?.receive(text) == false) sharing.say("Copy the whole message your friend sent, then tap Paste a list")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Friends") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { IconButton(onClick = { sharing?.scan() }) { Icon(Icons.Outlined.QrCodeScanner, "Scan a code") } },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.readableWidth(820.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "mine") {
                    ContentCard {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Swap lists with friends", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Send your watches in a message or show a QR code. When a friend sends theirs back, see what you have in common and what's on their wish list.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(onClick = { sharing?.open(ShareTarget.MyList()) }, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                                Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(ButtonDefaults.IconSize))
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text("Share my watches")
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = { sharing?.scan() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                                    Icon(Icons.Outlined.QrCodeScanner, null, Modifier.size(ButtonDefaults.IconSize))
                                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                    Text("Scan a code", maxLines = 1)
                                }
                                FilledTonalButton(onClick = { paste() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                                    Icon(Icons.Outlined.ContentPaste, null, Modifier.size(ButtonDefaults.IconSize))
                                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                    Text("Paste a list", maxLines = 1)
                                }
                            }
                        }
                    }
                }
                val rows = friends
                if (rows == null) {
                    item(key = "loading") { LoadingBlock() }
                } else if (rows.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(Icons.Outlined.Group, "No friends added yet", "Scan a friend's code, or copy the message they sent and paste it here. You can also share their message straight to Watch-Watcher.")
                    }
                } else {
                    items(rows, key = { it.friend.id }) { row -> FriendCard(row) { onOpenFriend(row.friend.id) } }
                }
            }
        }
    }
}

@Composable
private fun FriendCard(row: FriendRow, onClick: () -> Unit) {
    Card(onClick, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(row.friend.list.name)
            Column(Modifier.weight(1f)) {
                Text(row.friend.list.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(row.friend.list.describe(), style = MaterialTheme.typography.bodyMedium)
                Text(
                    listOfNotNull(row.inCommon.takeIf { it > 0 }?.let { "$it in common" }, "shared ${Fmt.relative(row.friend.list.sharedAt)}").joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Avatar(name: String) {
    Box(Modifier.size(52.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.tertiaryContainer), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
    }
}

data class FriendUiState(
    val loading: Boolean = true,
    val friend: Friend? = null,
    val catalog: Map<String, CatalogWatchEntity> = emptyMap(),
    val inCommon: InCommon = InCommon(emptySet(), emptySet(), emptySet(), emptySet()),
    val myWanted: Set<String> = emptySet(),
    val myOwned: Set<String> = emptySet(),
)

class FriendViewModel(private val c: AppContainer, private val id: Long) : ViewModel() {
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val messages: SharedFlow<String> = _messages

    val state: StateFlow<FriendUiState> = combine(c.friends.observe(id), c.collection.items) { friend, _ ->
        if (friend == null) return@combine FriendUiState(loading = false)
        val mine = c.friends.myList()
        val ids = (friend.list.owned + friend.list.wanted).map { it.catalogId }.distinct()
        val found = ids.chunked(400).flatMap { c.database.catalogDao().getAll(it) }.associateBy { it.id }
        FriendUiState(
            false, friend, found, InCommon.of(mine, friend.list),
            mine.wanted.mapTo(HashSet()) { it.matchKey }, mine.owned.mapTo(HashSet()) { it.matchKey },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FriendUiState())

    fun want(watch: CatalogWatchEntity) = viewModelScope.launch {
        c.trackWanted(c.collection.addFromCatalog(watch, OwnershipStatus.WISHLIST))
        _messages.emit("Added ${watch.brand} ${watch.model} to Wanted")
    }

    fun remove(then: () -> Unit) = viewModelScope.launch {
        c.friends.remove(id)
        then()
    }
}

private enum class FriendTab { OWNED, WANTED, IN_COMMON }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendScreen(friendId: Long, onBack: () -> Unit, onOpenWatch: (String) -> Unit, onSearch: (String) -> Unit) {
    val container = appContainer()
    val vm: FriendViewModel = viewModel { FriendViewModel(container, friendId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var picked by rememberSaveable { mutableStateOf<FriendTab?>(null) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    val friend = state.friend
    val name = friend?.list?.name.orEmpty()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (friend != null) Text("Shared ${Fmt.relative(friend.list.sharedAt)}", style = MaterialTheme.typography.bodySmall)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { if (friend != null) IconButton(onClick = { confirmRemove = true }) { Icon(Icons.Outlined.Delete, "Remove friend") } },
            )
        },
    ) { padding ->
        if (friend == null) {
            if (state.loading) LoadingBlock(Modifier.padding(padding))
            else EmptyState(Icons.Outlined.Group, "This friend was removed", "Ask them to share their list again to see it here.", Modifier.padding(padding))
            return@Scaffold
        }
        val list = friend.list
        val tab = picked ?: if (list.owned.isEmpty()) FriendTab.WANTED else FriendTab.OWNED
        val common = state.inCommon
        val total = common.total
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.readableWidth(820.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "tabs") {
                    ConnectedChoice(
                        FriendTab.entries, tab,
                        { when (it) { FriendTab.OWNED -> "Owned · ${list.owned.size}"; FriendTab.WANTED -> "Wanted · ${list.wanted.size}"; FriendTab.IN_COMMON -> "In common · $total" } },
                        { picked = it }, Modifier.fillMaxWidth(),
                    )
                }
                fun watches(title: String?, watches: List<ListedWatch>, prefix: String) = section(title, watches, prefix, state, vm, name, onOpenWatch, onSearch)
                when (tab) {
                    FriendTab.OWNED -> if (list.owned.isEmpty()) nothing("$name didn't share the watches they own") else watches(null, list.owned, "o")
                    FriendTab.WANTED -> if (list.wanted.isEmpty()) nothing("$name didn't share a wish list") else {
                        item(key = "gifts") {
                            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.tertiaryContainer) {
                                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.CardGiftcard, null)
                                    Text("Gift ideas for $name", style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                        watches(null, list.wanted, "w")
                    }
                    FriendTab.IN_COMMON -> if (total == 0) nothing("No watches in common yet") else {
                        watches("You both own", list.owned.filter { it.matchKey in common.bothOwn }, "bo")
                        watches("You both want", list.wanted.filter { it.matchKey in common.bothWant }, "bw")
                        watches("$name owns one you want", list.owned.filter { it.matchKey in common.youWantTheyOwn }, "yw")
                        watches("You own one $name wants", list.wanted.filter { it.matchKey in common.theyWantYouOwn }, "tw")
                    }
                }
            }
        }
    }

    if (confirmRemove && LocalTabInView.current) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove $name?") },
            text = { Text("Their list is deleted from this device. Your own watches don't change.") },
            confirmButton = { TextButton(onClick = { confirmRemove = false; vm.remove(onBack) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}

private fun LazyListScope.nothing(text: String) = item(key = "nothing") { EmptyState(Icons.Outlined.Group, text, "You can ask them to share their list again.") }

private fun LazyListScope.section(
    title: String?,
    watches: List<ListedWatch>,
    prefix: String,
    state: FriendUiState,
    vm: FriendViewModel,
    friend: String,
    onOpenWatch: (String) -> Unit,
    onSearch: (String) -> Unit,
) {
    if (watches.isEmpty()) return
    if (title != null) item(key = "title:$prefix") { Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium) }
    items(watches.distinctBy { it.matchKey }, key = { "$prefix:${it.matchKey}" }) { w ->
        FriendWatch(w, state.catalog[w.catalogId], w.matchKey in state.myOwned, w.matchKey in state.myWanted, friend, vm, onOpenWatch, onSearch)
    }
}

@Composable
private fun FriendWatch(
    w: ListedWatch,
    known: CatalogWatchEntity?,
    owned: Boolean,
    wanted: Boolean,
    friend: String,
    vm: FriendViewModel,
    onOpenWatch: (String) -> Unit,
    onSearch: (String) -> Unit,
) {
    val context = LocalContext.current
    val sharing = LocalSharing.current
    val open = { if (known != null) onOpenWatch(known.id) else onSearch(w.name) }
    LongPressMenuBox(
        title = w.name,
        onClick = open,
        shape = MaterialTheme.shapes.large,
        actions = buildList {
            add(if (known != null) MenuAction("View details", Icons.Outlined.Visibility, onClick = open) else MenuAction("Search for it", Icons.Outlined.Search, onClick = open))
            if (known != null && !owned && !wanted) add(MenuAction("Add to Wanted", Icons.Outlined.FavoriteBorder) { vm.want(known) })
            add(MenuAction("Tell $friend you like it", Icons.Outlined.ThumbUp) { context.shareText("Love the ${w.name} on your list! 👌") })
            if (known != null) add(MenuAction("Share this watch", Icons.Outlined.Share) { sharing?.watch(catalogId = known.id) })
        },
    ) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                WatchArt(w.brand, known?.imageUrl, Modifier.size(72.dp), shape = MaterialTheme.shapes.medium)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(w.brand.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    Text(w.model, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val note = when { owned -> "You own this too"; wanted -> "On your Wanted list"; else -> w.reference }
                    if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}
