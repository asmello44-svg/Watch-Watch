package com.watchwatcher.app.ui.detail

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.watchwatcher.app.data.accuracy.AccuracyMath
import com.watchwatcher.app.data.accuracy.ReferenceTime
import com.watchwatcher.app.data.accuracy.TrueTime
import com.watchwatcher.app.data.accuracy.Verdict
import com.watchwatcher.app.data.db.AccuracyReadingEntity
import com.watchwatcher.app.ui.common.ContentCard
import com.watchwatcher.app.ui.common.StatTile
import com.watchwatcher.app.ui.theme.WatchTheme
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import com.watchwatcher.app.ui.common.LocalTabInView

/** How the watch keeps time, from checks against network time. Shown for watches the user owns. */
@Composable
fun AccuracyCard(state: DetailUiState, vm: WatchDetailViewModel) {
    var checking by remember { mutableStateOf(false) }
    val summary = state.accuracy
    val movementType = state.catalog?.movementType
    val ext = WatchTheme.extended
    ContentCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Timer, null, tint = MaterialTheme.colorScheme.primary)
            Text("Accuracy", style = MaterialTheme.typography.titleMediumEmphasized)
        }
        Spacer(Modifier.size(8.dp))
        if (summary.run.isEmpty()) {
            Text(
                "Check how this watch keeps time against network time. Check again a day or two later to see how many seconds it gains or loses each day.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val rate = summary.rate
                StatTile(
                    "Rate",
                    rate?.let { AccuracyMath.formatRate(it.secondsPerDay) } ?: "Check again later",
                    Modifier.weight(1f),
                    supporting = rate?.let { AccuracyMath.verdictText(it.verdict, movementType) }
                        ?: "Needs ${AccuracyMath.MIN_SPAN_HOURS.toInt()} h between checks",
                    supportingColor = when (rate?.verdict) {
                        Verdict.EXCELLENT -> ext.gain
                        Verdict.CHECK -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    container = MaterialTheme.colorScheme.primaryContainer,
                )
                StatTile(
                    "Last check",
                    summary.currentOffsetSeconds?.let { AccuracyMath.formatOffset(it) } ?: "—",
                    Modifier.weight(1f),
                    supporting = summary.currentOffsetSeconds?.let { if (it >= 0) "ahead" else "behind" },
                    container = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
            if (summary.rate?.verdict == Verdict.CHECK) {
                Spacer(Modifier.size(8.dp))
                Text(
                    if (AccuracyMath.isQuartz(movementType)) "A quartz watch drifting this much usually needs a new battery or a check-up."
                    else "If it stays like this after a few days of normal wear, a watchmaker can regulate it, often as part of a service.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.size(8.dp))
            summary.run.take(5).forEach { r -> ReadingRow(r, onDelete = { vm.deleteReading(r.id) }) }
            if (summary.run.size > 5) {
                Text("…and ${summary.run.size - 5} earlier checks in this run", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (summary.run.firstOrNull()?.source == AccuracyReadingEntity.SOURCE_PHONE) {
                Text(
                    "Measured against the phone's clock: network time wasn't available.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        FilledTonalButton(onClick = { checking = true }, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Outlined.Timer, null, Modifier.size(18.dp))
            Text("  Check accuracy")
        }
    }
    if (checking && LocalTabInView.current) {
        AccuracyCheckDialog(
            suggestNewRun = summary.run.isEmpty() || (summary.run.first().takenAt < System.currentTimeMillis() - 30L * 86_400_000),
            onDismiss = { checking = false },
            onSave = { reference, offsetMs, startsRun ->
                checking = false
                vm.addReading(reference, offsetMs, startsRun)
            },
        )
    }
}

@Composable
private fun ReadingRow(r: AccuracyReadingEntity, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                AccuracyMath.formatOffset(r.offsetMs / 1000.0) + if (r.offsetMs >= 0) " ahead" else " behind",
                style = MaterialTheme.typography.bodyLargeEmphasized,
            )
            Text(
                READING_TIME.format(ZonedDateTime.ofInstant(Instant.ofEpochMilli(r.takenAt), ZoneId.systemDefault())) +
                    if (r.startsRun) " · watch set" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Delete this check") }
    }
}

private val READING_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")

/**
 * Two steps: tap the moment the seconds hand reaches 12, then confirm the hour and minute the watch showed.
 * The difference from network time is the watch's offset.
 */
@Composable
fun AccuracyCheckDialog(
    suggestNewRun: Boolean,
    onDismiss: () -> Unit,
    onSave: (reference: ReferenceTime, offsetMs: Long, startsRun: Boolean) -> Unit,
    clock: () -> ReferenceTime = TrueTime::now,
) {
    val context = LocalContext.current
    val is24h = remember { DateFormat.is24HourFormat(context) }
    var tapped by remember { mutableStateOf<ReferenceTime?>(null) }
    var now by remember { mutableStateOf(clock()) }
    var minuteShift by remember { mutableIntStateOf(0) }
    var newRun by remember { mutableStateOf(suggestNewRun) }

    LaunchedEffect(tapped) {
        while (tapped == null) {
            now = clock()
            delay(100)
        }
    }

    val zone = ZoneId.systemDefault()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Timer, null) },
        title = { Text(if (tapped == null) "Check accuracy" else "What did your watch show?") },
        text = {
            val ref = tapped
            if (ref == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Watch the seconds hand. Tap Now at the moment it reaches 12.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        ZonedDateTime.ofInstant(Instant.ofEpochMilli(now.millis), zone).format(if (is24h) CLOCK_24 else CLOCK_12),
                        style = MaterialTheme.typography.displaySmall,
                        modifier = Modifier.semantics { contentDescription = "Reference time" },
                    )
                    Text(
                        if (now.fromNetwork) "Network time" else "Phone clock (network time isn't available)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { tapped = clock() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Now", style = MaterialTheme.typography.headlineSmall) }
                }
            } else {
                // The minute the watch most likely showed: the reference time rounded to the nearest minute.
                val base = ZonedDateTime.ofInstant(Instant.ofEpochMilli(ref.millis), zone)
                    .plusSeconds(30).withSecond(0).withNano(0)
                val shown = base.plusMinutes(minuteShift.toLong())
                val offsetMs = AccuracyMath.offsetMs(ref.millis, shown.hour, shown.minute, zone)
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Set the hour and minute your watch showed when you tapped.", style = MaterialTheme.typography.bodyLarge)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        FilledTonalIconButton(onClick = { minuteShift-- }) { Icon(Icons.Outlined.Remove, "One minute earlier") }
                        Text(
                            shown.format(if (is24h) WATCH_24 else WATCH_12),
                            style = MaterialTheme.typography.displaySmall,
                            textAlign = TextAlign.Center,
                        )
                        FilledTonalIconButton(onClick = { minuteShift++ }) { Icon(Icons.Outlined.Add, "One minute later") }
                    }
                    val seconds = offsetMs / 1000.0
                    Text(
                        "Your watch is " + AccuracyMath.formatOffset(seconds).removePrefix("+").removePrefix("−") +
                            if (offsetMs >= 0) " ahead" else " behind",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (kotlin.math.abs(seconds) < 60) MaterialTheme.colorScheme.primary else Color.Unspecified,
                    )
                    ListItem(
                        headlineContent = { Text("Start a new run") },
                        supportingContent = { Text("Turn on if you've just set the watch or had it serviced") },
                        trailingContent = { Switch(newRun, { newRun = it }) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        },
        confirmButton = {
            val ref = tapped
            if (ref != null) {
                TextButton(onClick = {
                    val base = ZonedDateTime.ofInstant(Instant.ofEpochMilli(ref.millis), zone).plusSeconds(30).withSecond(0).withNano(0)
                    val shown = base.plusMinutes(minuteShift.toLong())
                    onSave(ref, AccuracyMath.offsetMs(ref.millis, shown.hour, shown.minute, zone), newRun)
                }) { Text("Save") }
            }
        },
        dismissButton = {
            Row {
                if (tapped != null) TextButton(onClick = { tapped = null; minuteShift = 0 }) { Text("Retry") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

private val CLOCK_24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val CLOCK_12: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm:ss a")
private val WATCH_24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val WATCH_12: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm")
