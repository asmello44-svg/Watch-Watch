package com.watchwatcher.app.ui.share

import android.util.Log
import android.view.View
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.share.FriendCode
import com.watchwatcher.app.data.share.FriendList
import com.watchwatcher.app.data.share.KeepNote
import com.watchwatcher.app.data.share.QrCodes
import com.watchwatcher.app.data.share.SharePicture
import com.watchwatcher.app.data.share.ShareText
import com.watchwatcher.app.data.share.SharedWatch
import com.watchwatcher.app.data.share.WatchLinks
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.shareText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareSheets(sharing: Sharing) {
    val target = sharing.current ?: return
    ModalBottomSheet(onDismissRequest = sharing::close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (target) {
                is ShareTarget.Watch -> ShareWatch(target, sharing)
                is ShareTarget.Versus -> ShareVersus(target, sharing)
                is ShareTarget.MyList -> ShareMyList(target, sharing)
            }
        }
    }
}

/** What to say along with a shared watch. */
internal fun captions(w: SharedWatch): List<Pair<String, String>> = buildList {
    when (w.status) {
        OwnershipStatus.OWNED -> add("My watch" to "My ${w.name}")
        OwnershipStatus.WISHLIST -> add("On my wish list" to "On my wish list: the ${w.name}")
        else -> Unit
    }
    add("Look at this" to "Have a look at the ${w.name}")
    add("What do you think?" to "What do you think of the ${w.name}?")
    if (w.status != OwnershipStatus.OWNED) add("Should I buy it?" to "Should I buy the ${w.name}?")
}

@Composable
private fun ColumnScope.ShareWatch(target: ShareTarget.Watch, sharing: Sharing) {
    val container = appContainer()
    val context = LocalContext.current
    val watch by produceState<SharedWatch?>(null, target) {
        value = container.sharedWatch(target.itemId, target.catalogId).also { if (it == null) sharing.close() }
    }
    val w = watch
    if (w == null) {
        Preview(Drawing.Busy, 4f / 5f)
        return
    }
    var showQr by rememberSaveable(target) { mutableStateOf(target.qr) }
    if (showQr) {
        SheetTitle(w.name)
        QrPanel(WatchLinks.forQr(w), "QR code for the ${w.name}")
        Hint("Any phone's camera can scan this to open the watch's web page. Scanned in Watch-Watcher, it opens the watch itself.")
        TonalAction("Share as a picture", Icons.Outlined.Image, Modifier.fillMaxWidth()) { showQr = false }
        return
    }
    val drawing by picture(w) { shareCards.watch(w) }
    val picture = (drawing as? Drawing.Ready)?.picture
    val captions = remember(w) { captions(w) }
    var said by rememberSaveable(target) { mutableIntStateOf(0) }
    val words = captions[said.coerceIn(captions.indices)].second
    SheetTitle("Share this watch")
    Preview(drawing, 1080f / 1350f)
    Chips(captions.map { it.first }, said) { said = it }
    MainAction("Share picture", Icons.Outlined.Image, picture != null) { picture?.let { context.sharePicture(it.uri, words) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TonalAction("QR code", Icons.Outlined.QrCode2, Modifier.weight(1f)) { showQr = true }
        TonalAction("Link only", Icons.Outlined.Link, Modifier.weight(1f)) { context.shareText("$words\n${WatchLinks.page(w)}", w.name) }
    }
    KeepAction(drawing != Drawing.Busy) { context.saveToKeep(KeepNote.watch(w, words, picture?.uri)) }
}

@Composable
private fun ColumnScope.ShareVersus(target: ShareTarget.Versus, sharing: Sharing) {
    val container = appContainer()
    val context = LocalContext.current
    val pair by produceState<Pair<SharedWatch, SharedWatch>?>(null, target) {
        val a = container.sharedWatch(target.first)
        val b = container.sharedWatch(target.second)
        if (a == null || b == null) sharing.close() else value = a to b
    }
    SheetTitle("Ask which one")
    val (a, b) = pair ?: run { Preview(Drawing.Busy, 1f); return }
    val drawing by picture(a to b) { shareCards.versus(a, b) }
    val picture = (drawing as? Drawing.Ready)?.picture
    Preview(drawing, 1f)
    Hint("Send it to a friend or a group chat, and let them answer A or B.")
    MainAction("Share picture", Icons.Outlined.Image, picture != null) {
        picture?.let { context.sharePicture(it.uri, "Which one should I get?\nA) ${a.name}\nB) ${b.name}") }
    }
    KeepAction(drawing != Drawing.Busy) { context.saveToKeep(KeepNote.versus(a, b, picture?.uri)) }
}

@Composable
private fun ColumnScope.ShareMyList(target: ShareTarget.MyList, sharing: Sharing) {
    val container = appContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val everything by produceState<FriendList?>(null) { value = container.friends.myList() }
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    var owned by rememberSaveable { mutableStateOf(target.owned) }
    var wanted by rememberSaveable { mutableStateOf(target.wanted) }
    var showQr by rememberSaveable { mutableStateOf(false) }
    var drawing by remember { mutableStateOf(false) }
    val s = settings
    val all = everything
    LaunchedEffect(s != null) {
        if (s != null && name == null) name = s.shareName.ifBlank { s.googleName.substringBefore(' ') }
    }
    SheetTitle("Share my watches")
    if (s == null || all == null) return
    val list = all.copy(name = name.orEmpty().trim(), owned = if (owned) all.owned else emptyList(), wanted = if (wanted) all.wanted else emptyList())
    fun remember() = scope.launch { container.settings.setShareName(name.orEmpty()) }

    if (showQr) {
        QrPanel(remember(list) { FriendCode.encode(list) }, "QR code for your watch list")
        Hint("Your friend opens Watch-Watcher, taps Profile, Friends, then Scan a code.")
        TonalAction("Other ways to share", Icons.AutoMirrored.Outlined.Send, Modifier.fillMaxWidth()) { showQr = false }
        return
    }
    OutlinedTextField(
        value = name.orEmpty(),
        onValueChange = { name = it.take(40) },
        label = { Text("Your name, as friends see it") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(owned, { owned = !owned }, { Text("Owned · ${all.owned.size}") }, enabled = all.owned.isNotEmpty())
        FilterChip(wanted, { wanted = !wanted }, { Text("Wanted · ${all.wanted.size}") }, enabled = all.wanted.isNotEmpty())
    }
    Hint("Only the watches' names are shared. Prices you paid, serial numbers, notes and papers stay with you.")
    val ready = !list.isEmpty
    MainAction("Send my list", Icons.AutoMirrored.Outlined.Send, ready) {
        remember()
        context.shareText(ShareText.list(list), "My watches")
    }
    // A long list makes a code too fine for a camera to read.
    val fits = remember(list) { ready && QrCodes.fits(FriendCode.encode(list)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TonalAction(if (drawing) "Drawing…" else "As a picture", Icons.Outlined.Image, Modifier.weight(1f), ready && !drawing) {
            remember()
            drawing = true
            scope.launch {
                try {
                    val title = if (list.name.isBlank()) "My watches" else "${list.name}’s watches"
                    val picture = container.shareCards.list(title, list.describe(), container.listed(owned, wanted))
                    context.sharePicture(picture.uri, title)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("Watch-Watcher", "Couldn't draw the list to share", e)
                    sharing.say("Couldn't make the picture. You can still send your list.")
                } finally {
                    drawing = false
                }
            }
        }
        TonalAction("QR code", Icons.Outlined.QrCode2, Modifier.weight(1f), fits) {
            remember()
            showQr = true
        }
    }
    KeepAction(ready) { context.saveToKeep(KeepNote.list(list)) }
    if (ready && !fits) Hint("This list is too long for a QR code. Send it instead.")
}

/** The user's own watches with their pictures, owned ones first. */
private suspend fun AppContainer.listed(owned: Boolean, wanted: Boolean): List<SharedWatch> =
    database.collectionDao().getAll()
        .filter { (owned && it.status == OwnershipStatus.OWNED) || (wanted && it.status == OwnershipStatus.WISHLIST) }
        .sortedBy { it.status.ordinal }
        .mapNotNull { sharedWatch(it.id, null) }

/** A picture being drawn, ready to send, or impossible to make (no room left on the phone, for example). */
internal sealed interface Drawing {
    data object Busy : Drawing
    data object Failed : Drawing
    class Ready(val picture: SharePicture) : Drawing
}

@Composable
private fun picture(key: Any, draw: suspend AppContainer.() -> SharePicture) =
    appContainer().let { c ->
        produceState<Drawing>(Drawing.Busy, key) {
            value = Drawing.Busy
            value = try {
                Drawing.Ready(c.draw())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Watch-Watcher", "Couldn't draw the picture to share", e)
                Drawing.Failed
            }
        }
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Preview(drawing: Drawing, ratio: Float) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.height(340.dp).aspectRatio(ratio, matchHeightConstraintsFirst = true),
    ) {
        when (drawing) {
            is Drawing.Ready -> Image(drawing.picture.bitmap.asImageBitmap(), "The picture that will be shared", contentScale = ContentScale.Fit)
            Drawing.Busy -> Box(contentAlignment = Alignment.Center) { LoadingIndicator() }
            Drawing.Failed -> Box(Modifier.padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Couldn't make the picture. You can still share the link or the QR code.", textAlign = TextAlign.Center)
            }
        }
    }
}

/** A QR code, always black on white and with the screen at full brightness, so it scans in any theme. */
@Composable
private fun QrPanel(text: String, description: String) {
    val code by produceState<android.graphics.Bitmap?>(null, text) { value = withContext(Dispatchers.Default) { QrCodes.bitmap(text, 720) } }
    BrightScreen()
    Surface(shape = MaterialTheme.shapes.extraLarge, color = Color.White, modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f)) {
        code?.let { Image(it.asImageBitmap(), description, Modifier.padding(8.dp).clip(MaterialTheme.shapes.small), filterQuality = FilterQuality.None) }
    }
}

@Composable
private fun BrightScreen() {
    val view = LocalView.current
    val activity = LocalActivity.current
    DisposableEffect(view) {
        // The sheet is a window of its own; the one in front decides the brightness.
        val window: Window? = view.dialogWindow() ?: activity?.window
        val before = window?.attributes?.screenBrightness
        fun set(value: Float) = window?.let { it.attributes = it.attributes.apply { screenBrightness = value } }
        set(1f)
        onDispose { before?.let(::set) }
    }
}

private fun View.dialogWindow(): Window? =
    generateSequence(this as Any?) { (it as? View)?.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window

@Composable
private fun SheetTitle(text: String) =
    Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)

@Composable
private fun Hint(text: String) = Text(
    text,
    Modifier.fillMaxWidth(),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
)

@Composable
private fun Chips(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        labels.forEachIndexed { i, label -> FilterChip(selected == i, { onSelect(i) }, { Text(label) }) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainAction(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick, modifier = Modifier.fillMaxWidth(), enabled = enabled, shapes = ButtonDefaults.shapes()) { Labelled(label, icon) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TonalAction(label: String, icon: ImageVector, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalButton(onClick, modifier = modifier, enabled = enabled, shapes = ButtonDefaults.shapes()) { Labelled(label, icon) }
}

@Composable
private fun KeepAction(enabled: Boolean, onClick: () -> Unit) =
    TonalAction("Save to Google Keep", Icons.AutoMirrored.Outlined.NoteAdd, Modifier.fillMaxWidth(), enabled, onClick)

@Composable
private fun Labelled(label: String, icon: ImageVector) {
    Icon(icon, null, Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
    Text(label, maxLines = 1)
}
