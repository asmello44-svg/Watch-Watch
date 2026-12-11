package com.watchwatcher.app.ui.settings

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.ui.common.openUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** A library the app is built with, from assets/licenses/libraries.json (tools/open_source_licenses.py). */
@Serializable
data class OpenSourceLibrary(
    val name: String,
    val artifact: String,
    val version: String = "",
    val license: String,
    val licenseUrl: String? = null,
    val website: String? = null,
    val notices: List<String> = emptyList(),
)

object OpenSourceLicenses {
    fun libraries(context: Context): List<OpenSourceLibrary> =
        context.assets.open("licenses/libraries.json").use { input ->
            Http.json.decodeFromString(ListSerializer(OpenSourceLibrary.serializer()), input.readBytes().decodeToString())
        }

    fun apacheLicense(context: Context): String =
        context.assets.open("licenses/apache-2.0.txt").use { it.readBytes().decodeToString() }
}

/** Settings → Open-source licenses: every library the app is built with, its license and notices. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenSourceLicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val libraries by produceState<List<OpenSourceLibrary>>(emptyList()) {
        value = withContext(Dispatchers.IO) { runCatching { OpenSourceLicenses.libraries(context) }.getOrDefault(emptyList()) }
    }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var showApache by rememberSaveable { mutableStateOf(false) }
    FullScreen("Open-source licenses", onDismiss) {
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            item(key = "intro") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Watch-Watcher is built with these open-source libraries. Tap one for its license and notices.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = { showApache = true }) { Text("Read the Apache License 2.0") }
                }
            }
            items(libraries, key = { it.artifact }) { lib ->
                ListItem(
                    headlineContent = { Text(lib.name) },
                    supportingContent = { Text(listOf(lib.version, lib.license).filter { it.isNotBlank() }.joinToString(" · ")) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.clickable(onClickLabel = "Show license") { expanded = if (expanded == lib.artifact) null else lib.artifact },
                )
                if (expanded == lib.artifact) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(lib.artifact, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        lib.notices.forEach { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (lib.license == APACHE) TextButton(onClick = { showApache = true }) { Text("License text") }
                            else lib.licenseUrl?.let { url -> TextButton(onClick = { context.openUrl(url) }) { Text("License text") } }
                            lib.website?.let { url -> TextButton(onClick = { context.openUrl(url) }) { Text("Website") } }
                        }
                    }
                }
            }
        }
    }
    if (showApache) {
        val text by produceState("") { value = withContext(Dispatchers.IO) { runCatching { OpenSourceLicenses.apacheLicense(context) }.getOrDefault("") } }
        FullScreen(APACHE, onDismiss = { showApache = false }) {
            Text(
                text,
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

private const val APACHE = "Apache License 2.0"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullScreen(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Close") } },
                )
                content()
            }
        }
    }
}
