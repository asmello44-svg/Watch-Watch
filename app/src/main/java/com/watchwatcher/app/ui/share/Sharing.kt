package com.watchwatcher.app.ui.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.watchwatcher.app.data.share.FriendCode
import com.watchwatcher.app.data.share.KeepNote
import com.watchwatcher.app.data.share.ScanResult
import com.watchwatcher.app.data.share.SharedThing
import com.watchwatcher.app.data.share.SharedWatch
import com.watchwatcher.app.data.specs.ManufacturerSpecsService
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.openUrl
import com.watchwatcher.app.ui.navigation.FriendRoute
import com.watchwatcher.app.ui.navigation.ImportRoute
import com.watchwatcher.app.ui.navigation.WatchRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the share sheet is open for. */
@Serializable
sealed interface ShareTarget {
    /** One watch: from the user's own list, the watch database, or both. [qr] opens it on the QR code. */
    @Serializable
    data class Watch(val itemId: Long = 0, val catalogId: String? = null, val qr: Boolean = false) : ShareTarget

    /** Two watches to choose between, each "item:<id>" or "catalog:<id>". */
    @Serializable
    data class Versus(val first: String, val second: String) : ShareTarget

    /** The user's own watches. */
    @Serializable
    data class MyList(val owned: Boolean = true, val wanted: Boolean = true) : ShareTarget
}

/** Sharing, from anywhere in the app: any screen can open the share sheet or the code scanner. */
@Stable
class Sharing internal constructor(
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val target: MutableState<ShareTarget?>,
    private val context: () -> Context,
    private val navigate: (Any) -> Unit,
) {
    internal val current: ShareTarget? get() = target.value

    fun open(what: ShareTarget) { target.value = what }
    fun watch(itemId: Long = 0, catalogId: String? = null) = open(ShareTarget.Watch(itemId, catalogId))
    fun qr(itemId: Long = 0, catalogId: String? = null) = open(ShareTarget.Watch(itemId, catalogId, qr = true))
    fun close() { target.value = null }

    /** Opens the camera to read a watch's QR code or a friend's list. */
    fun scan() = container.codeScanner.scan(context()) { result ->
        when (result) {
            is ScanResult.Read -> scope.launch {
                if (!receive(result.text)) say("That code isn't a watch or a friend's list")
            }
            is ScanResult.Problem -> say(result.message)
            ScanResult.Cancelled -> Unit
        }
    }

    /** Opens what [text] holds: a watch, a friend's list or a web page. False when it's none of them. */
    suspend fun receive(text: String): Boolean {
        when (val thing = container.friends.recognize(text, ManufacturerSpecsService::firstUrlIn)) {
            is SharedThing.Watch -> navigate(WatchRoute(catalogId = thing.catalogId))
            is SharedThing.Page -> navigate(ImportRoute(thing.url))
            is SharedThing.Web -> context().openUrl(thing.url)
            SharedThing.List -> Unit // The question about adding it opens by itself.
            SharedThing.Unknown -> {
                if (FriendCode.isIn(text)) say("Part of that list is missing. Ask your friend to send it again, and copy the whole message.")
                return FriendCode.isIn(text)
            }
        }
        return true
    }

    internal fun answerOffer(add: Boolean) = scope.launch {
        val list = container.friends.offered.value ?: return@launch
        container.friends.dismissOffer()
        if (!add) return@launch
        val id = container.friends.add(list)
        if (id == null) say("That's your own list") else navigate(FriendRoute(id))
    }

    fun say(message: String) = Toast.makeText(context(), message, Toast.LENGTH_LONG).show()
}

val LocalSharing = staticCompositionLocalOf<Sharing?> { null }

private val targetSaver = Saver<ShareTarget?, String>(
    save = { it?.let { t -> Json.encodeToString(ShareTarget.serializer(), t) } ?: "" },
    restore = { if (it.isEmpty()) null else runCatching { Json.decodeFromString(ShareTarget.serializer(), it) }.getOrNull() },
)

/** Provides [LocalSharing] to the app and shows its sheets over whatever is on screen. */
@Composable
fun SharingHost(navigate: (Any) -> Unit, content: @Composable (Sharing) -> Unit) {
    val container = appContainer()
    val context by rememberUpdatedState(LocalContext.current)
    // These jobs end by opening a page or a sheet, which only the main thread may do.
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val go by rememberUpdatedState(navigate)
    val target = rememberSaveable(stateSaver = targetSaver) { mutableStateOf(null) }
    val sharing = remember { Sharing(container, scope, target, { context }, { go(it) }) }
    CompositionLocalProvider(LocalSharing provides sharing) {
        content(sharing)
        ShareSheets(sharing)
        FriendOffer(sharing)
    }
}

/** A friend's list arrived: nothing is kept until the user says so. */
@Composable
private fun FriendOffer(sharing: Sharing) {
    val offered by appContainer().friends.offered.collectAsStateWithLifecycle()
    val list = offered ?: return
    AlertDialog(
        onDismissRequest = { sharing.answerOffer(false) },
        title = { Text("Add ${list.name} to your friends?") },
        text = { Text("They shared their watches: ${list.describe()}. The list stays on this device, and a newer one from them replaces it.") },
        confirmButton = { TextButton(onClick = { sharing.answerOffer(true) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = { sharing.answerOffer(false) }) { Text("Not now") } },
    )
}

/** The watch as others may see it. [key] is "item:<id>" or "catalog:<id>". */
internal suspend fun AppContainer.sharedWatch(key: String): SharedWatch? = when (key.substringBefore(':')) {
    "item" -> sharedWatch(key.substringAfter(':').toLongOrNull() ?: 0, null)
    else -> sharedWatch(0, key.substringAfter(':'))
}

internal suspend fun AppContainer.sharedWatch(itemId: Long, catalogId: String?): SharedWatch? {
    val item = if (itemId > 0) database.collectionDao().get(itemId) else null
    val listed = (item?.catalogId ?: catalogId)?.let { database.catalogDao().get(it) }
    return SharedWatch.of(item, listed)
}

/** Opens the note in Google Keep, or Keep's page in the Play Store when it isn't on this device. */
internal fun Context.saveToKeep(note: KeepNote) {
    try {
        startActivity(note.intent())
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "Google Keep isn't on this device. Here is its Play Store page.", Toast.LENGTH_LONG).show()
        openUrl(KeepNote.STORE_PAGE)
    }
}

internal fun Context.sharePicture(uri: Uri, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
        // Also what the share menu's preview reads.
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "No app on this device can share a picture", Toast.LENGTH_LONG).show()
    }
}
