package com.watchwatcher.app.ui.edit

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.appContainer
import java.io.File

/** Fills the form in from a photo: of the warranty card, receipt or tag, or of the watch's own caseback. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SnapPanel(snap: SnapState, vm: EditItemViewModel, canKeep: Boolean, openCamera: Boolean = false) {
    val context = LocalContext.current
    val dir = appContainer().snaps
    // Outlives the app being closed to make room for the camera.
    var taking by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val photo = taking
        taking = null
        if (taken && photo != null) vm.readPhoto(context.applicationContext, photo.toUri())
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { photo: Uri? ->
        if (photo != null) vm.readPhoto(context.applicationContext, photo)
    }
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    fun takePhoto() {
        val target = newPhoto(context, dir)
        taking = target.toString()
        try {
            camera.launch(target)
        } catch (_: ActivityNotFoundException) {
            taking = null
            vm.photoProblem("This device has no camera app. Choose a photo instead.")
        }
    }
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (openCamera && !opened) {
            opened = true
            if (hasCamera) takePhoto()
        }
    }

    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    snap.reading -> LoadingIndicator(Modifier.size(32.dp))
                    snap.filled.isNotEmpty() -> Icon(Icons.Outlined.CheckCircle, null)
                    else -> Icon(Icons.Outlined.DocumentScanner, null)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            snap.reading -> "Reading the photo…"
                            snap.filled.isNotEmpty() -> "Filled in from your photo"
                            else -> "Fill in from a photo"
                        },
                        style = MaterialTheme.typography.titleMediumEmphasized,
                    )
                    Text(
                        when {
                            snap.problem != null -> snap.problem
                            snap.filled.isNotEmpty() -> snap.filled.joinToString(", ").replaceFirstChar(Char::uppercase) + ". Check before you save."
                            else -> "Snap the warranty card, receipt, tag or caseback. The text is read on this device, and the photo stays on it."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (snap.options.isNotEmpty()) {
                Text("Which one is it?", style = MaterialTheme.typography.labelLarge)
                snap.options.forEach { w ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) { vm.pick(w) }.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WatchArt(w.brand, w.imageUrl, Modifier.size(52.dp), shape = MaterialTheme.shapes.medium)
                        Column(Modifier.weight(1f)) {
                            Text(w.model, style = MaterialTheme.typography.titleSmall)
                            Text(listOfNotNull(w.reference, w.dialColor?.let { "$it dial" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (snap.photo != null && !snap.reading && canKeep) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Keep the photo with this watch's documents", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(snap.keepPhoto, vm::keepPhoto)
                }
            }
            if (!snap.reading) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hasCamera) {
                        Button(
                            onClick = ::takePhoto,
                            shapes = ButtonDefaults.shapes(),
                        ) { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)); Text("  Take photo") }
                    }
                    OutlinedButton(
                        onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                    ) { Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp)); Text("  Pick from gallery") }
                }
            }
        }
    }
}

/** An empty file the camera app may write its photo to. Yesterday's are cleared away. */
private fun newPhoto(context: Context, dir: File): Uri {
    dir.mkdirs()
    val now = System.currentTimeMillis()
    dir.listFiles()?.filter { now - it.lastModified() > 24 * 60 * 60 * 1000L }?.forEach { it.delete() }
    return FileProvider.getUriForFile(context, "${context.packageName}.files", File(dir, "$now.jpg"))
}
