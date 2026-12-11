package com.watchwatcher.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.watchwatcher.app.R
import com.watchwatcher.app.data.backup.Connected
import com.watchwatcher.app.data.backup.GoogleBackup
import com.watchwatcher.app.data.settings.AppSettings
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LocalTabInView

/** What a "Sign in with Google" section can ask the view model to do. */
interface GoogleAccountActions {
    fun signIn()
    fun backUpNow()
    fun restore()
    fun keepBackup()
    fun keepDevice()
    fun signOut()
    fun dismissChoice()
}

@Composable
fun ColumnScope.GoogleAccountContent(
    s: AppSettings,
    busy: Boolean,
    choice: Connected.Choose?,
    actions: GoogleAccountActions,
    /** False where the screen already shows who is signed in. */
    showIdentity: Boolean = true,
) {
    var confirmRestore by rememberSaveable { mutableStateOf(false) }
    var confirmOverwrite by rememberSaveable { mutableStateOf(false) }

    if (s.googleEmail.isBlank()) {
        Text(
            "Sign in to back up your collection, Wanted list, price tracking and settings to your Google Drive. " +
                "Bring them back after reinstalling Watch-Watcher or on another phone or Googlebook.",
            style = MaterialTheme.typography.bodyMedium,
        )
        GoogleSignInButton(onClick = actions::signIn, enabled = !busy)
    } else {
        if (showIdentity) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        (s.googleName.ifBlank { s.googleEmail }).take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                if (s.googleName.isNotBlank()) Text(s.googleName, style = MaterialTheme.typography.titleMedium)
                Text(s.googleEmail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            s.backupConflict -> Notice(
                Icons.Outlined.SyncProblem,
                "Your Google backup and this device hold different data. Pick which to keep; automatic backups are paused until you do.",
                MaterialTheme.colorScheme.tertiaryContainer,
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { confirmRestore = true }, enabled = !busy, shapes = ButtonDefaults.shapes()) { Text("Use the backup") }
                    OutlinedButton(onClick = { confirmOverwrite = true }, enabled = !busy, shapes = ButtonDefaults.shapes()) { Text("Keep this device's") }
                }
            }
            s.backupError.isNotBlank() -> Notice(Icons.Outlined.ErrorOutline, s.backupError, MaterialTheme.colorScheme.errorContainer) {
                if (s.backupError == GoogleBackup.SIGN_IN_AGAIN) GoogleSignInButton(onClick = actions::signIn, enabled = !busy)
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.CloudDone, null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    if (s.lastBackupAt > 0) "Backed up ${Fmt.relative(s.lastBackupAt)}" else "Not backed up yet",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = actions::backUpNow, enabled = !busy && !s.backupConflict, shapes = ButtonDefaults.shapes()) { Text("Back up now") }
            OutlinedButton(onClick = { confirmRestore = true }, enabled = !busy, shapes = ButtonDefaults.shapes()) { Text("Restore") }
            TextButton(onClick = actions::signOut, enabled = !busy) { Text("Sign out") }
        }
        Text(
            "Backups go to a hidden Watch-Watcher folder in your Google Drive and update when you leave the app. " +
                "API keys and photos from your gallery aren't included.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())

    if (choice != null && LocalTabInView.current) {
        AlertDialog(
            onDismissRequest = actions::dismissChoice,
            icon = { Icon(Icons.Outlined.SyncProblem, null) },
            title = { Text("You already have a backup") },
            text = {
                Text(
                    "Your Google backup has ${choice.backup.describe()}. This device has ${choice.device.describe()}.\n\n" +
                        "Use the backup to replace what's on this device, or keep this device's watches and replace the backup.",
                )
            },
            confirmButton = { TextButton(onClick = actions::keepBackup) { Text("Use the backup") } },
            dismissButton = { TextButton(onClick = actions::keepDevice) { Text("Keep this device's") } },
        )
    }
    if (confirmRestore && LocalTabInView.current) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("Restore from Google?") },
            text = { Text("This replaces the watches, Wanted list, price tracking, saved stories and settings on this device with your backup.") },
            confirmButton = { TextButton(onClick = { confirmRestore = false; actions.keepBackup() }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("Cancel") } },
        )
    }
    if (confirmOverwrite && LocalTabInView.current) {
        AlertDialog(
            onDismissRequest = { confirmOverwrite = false },
            title = { Text("Replace your Google backup?") },
            text = { Text("Your backup will be replaced with the watches, price tracking and settings on this device.") },
            confirmButton = { TextButton(onClick = { confirmOverwrite = false; actions.keepDevice() }) { Text("Replace backup") } },
            dismissButton = { TextButton(onClick = { confirmOverwrite = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Notice(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color, actions: @Composable ColumnScope.() -> Unit = {}) {
    Surface(shape = MaterialTheme.shapes.large, color = color, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, null)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            actions()
        }
    }
}

/** The standard "Sign in with Google" button: Google's colors and logo, in light or dark to match the app. */
@Composable
fun GoogleSignInButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val container = if (dark) Color(0xFF131314) else Color.White
    val content = if (dark) Color(0xFFE3E3E3) else Color(0xFF1F1F1F)
    val stroke = if (dark) Color(0xFF8E918F) else Color(0xFF747775)
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 40.dp),
        shape = CircleShape,
        border = BorderStroke(1.dp, if (enabled) stroke else stroke.copy(alpha = 0.38f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container.copy(alpha = 0.38f),
            disabledContentColor = content.copy(alpha = 0.38f),
        ),
        contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
    ) {
        Image(painterResource(R.drawable.ic_google_g), contentDescription = null, modifier = Modifier.size(20.dp), alpha = if (enabled) 1f else 0.38f)
        Spacer(Modifier.width(10.dp))
        Text("Sign in with Google", fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}
