package com.watchwatcher.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.watchwatcher.app.ui.common.ContentCard

/** A PDF record of the collection for insurers: photos, serials, prices, values, receipts and warranty cards. */
@Composable
fun InsuranceReportCard(owned: Int, busy: Boolean, onShare: () -> Unit, onSave: () -> Unit) {
    ContentCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.primary)
            Text("Insurance report", style = MaterialTheme.typography.titleMediumEmphasized)
            if (busy) LoadingIndicator(Modifier.size(24.dp))
        }
        Spacer(Modifier.size(8.dp))
        Text(
            if (owned == 0) "Once you add watches you own, you can make a PDF record of them here."
            else "A PDF of the ${if (owned == 1) "watch" else "$owned watches"} you own, with photos, serial numbers, " +
                "prices, current values and your receipts and warranty cards. Send it to your insurer or keep a copy somewhere safe.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onShare, enabled = owned > 0 && !busy, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                Text("  Share PDF")
            }
            OutlinedButton(onClick = onSave, enabled = owned > 0 && !busy, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.SaveAlt, null, Modifier.size(18.dp))
                Text("  Save to Files")
            }
        }
    }
}
