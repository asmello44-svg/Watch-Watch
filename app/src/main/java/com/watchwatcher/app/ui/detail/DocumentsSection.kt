package com.watchwatcher.app.ui.detail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.watchwatcher.app.data.collection.CollectionRepository
import com.watchwatcher.app.data.db.DocumentKind
import com.watchwatcher.app.data.db.WatchDocumentEntity
import com.watchwatcher.app.ui.common.ContentCard
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.appContainer

/** Warranty date and photos of the receipt, warranty card and other papers for a watch the user owns. */
@Composable
fun DocumentsCard(state: DetailUiState, vm: WatchDetailViewModel, onEdit: () -> Unit) {
    val item = state.item ?: return
    val container = appContainer()
    var pendingKind by remember { mutableStateOf<DocumentKind?>(null) }
    var menu by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<WatchDocumentEntity?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val kind = pendingKind
        pendingKind = null
        if (uri != null && kind != null) vm.addDocument(kind, uri)
    }

    ContentCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Receipt, null, tint = MaterialTheme.colorScheme.primary)
            Text("Receipts & warranty", style = MaterialTheme.typography.titleMediumEmphasized)
        }
        Spacer(Modifier.size(8.dp))
        val now = System.currentTimeMillis()
        val until = item.warrantyUntil
        Text(
            when {
                until == null -> "No warranty end date yet."
                until < now -> "Warranty ended ${Fmt.date(until)}."
                until < now + CollectionRepository.WARRANTY_NOTICE_DAYS * 86_400_000 -> "Warranty ends soon: ${Fmt.date(until)}."
                else -> "Under warranty until ${Fmt.date(until)}."
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (until != null && until in now..(now + CollectionRepository.WARRANTY_NOTICE_DAYS * 86_400_000)) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
        )
        if (until == null) {
            TextButton(onClick = onEdit) { Text("Add the warranty end date") }
        } else {
            Text(
                "You'll get a reminder about a month before it ends.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        if (state.documents.isEmpty()) {
            Text(
                "Keep photos of the receipt and warranty card here. They're included in the insurance report.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.documents, key = { it.id }) { doc ->
                    Column(Modifier.width(96.dp).clickable { viewing = doc }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                            AsyncImage(
                                model = container.documents.file(doc),
                                contentDescription = doc.kind.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(96.dp).clip(MaterialTheme.shapes.medium),
                            )
                        }
                        Text(doc.kind.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.size(12.dp))
        Box {
            FilledTonalButton(onClick = { menu = true }, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.AddAPhoto, null, Modifier.size(18.dp))
                Text("  Add a photo")
            }
            DropdownMenu(menu, { menu = false }) {
                DocumentKind.entries.forEach { kind ->
                    DropdownMenuItem(
                        text = { Text(kind.label) },
                        onClick = {
                            menu = false
                            pendingKind = kind
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    )
                }
            }
        }
    }

    viewing?.let { doc ->
        AlertDialog(
            onDismissRequest = { viewing = null },
            title = { Text(doc.kind.label) },
            text = {
                Column {
                    AsyncImage(
                        model = container.documents.file(doc),
                        contentDescription = doc.kind.label,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                    )
                    Text("Added ${Fmt.date(doc.addedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { viewing = null }) { Text("Close") } },
            dismissButton = {
                TextButton(onClick = { vm.deleteDocument(doc); viewing = null }) {
                    Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp))
                    Text(" Delete")
                }
            },
        )
    }
}
