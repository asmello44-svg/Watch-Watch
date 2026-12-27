package com.watchwatcher.app.ui.edit

import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.collection.Provenance
import androidx.compose.material3.SuggestionChip
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchwatcher.app.data.collection.CalendarDates
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.ui.collection.label
import com.watchwatcher.app.ui.common.ConnectedChoice
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.SectionHeader
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.readableWidth
import com.watchwatcher.app.ui.common.LocalTabInView

private val CONDITIONS = listOf("New / unworn", "Excellent", "Very good", "Good", "Fair")

@Composable
fun EditItemScreen(
    itemId: Long,
    catalogId: String?,
    wishlist: Boolean,
    prefill: String,
    openCamera: Boolean,
    onDone: (savedItemId: Long?) -> Unit,
) {
    val container = appContainer()
    val vm: EditItemViewModel = viewModel { EditItemViewModel(container, itemId, catalogId, wishlist, prefill) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var datePickerFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { vm.saved.collect { onDone(it) } }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            vm.update { it.copy(imageUri = uri.toString()) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isNew) "Add watch" else "Edit watch") },
                navigationIcon = { IconButton(onClick = { onDone(null) }) { Icon(Icons.Outlined.Close, "Cancel") } },
                actions = { TextButton(onClick = vm::save) { Text("Save") } },
            )
        },
    ) { padding ->
        if (state.loading) {
            LoadingBlock(Modifier.padding(padding))
            return@Scaffold
        }
        val f = state.form
        Box(Modifier.padding(padding).fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.readableWidth(760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.isNew) SnapPanel(state.snap, vm, canKeep = f.status != OwnershipStatus.WISHLIST, openCamera = openCamera)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    WatchArt(f.brand.ifBlank { "?" }, f.imageUri, Modifier.size(112.dp), shape = MaterialTheme.shapes.extraLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)); Text("  Choose photo")
                        }
                        if (f.imageUri != null) TextButton(onClick = { vm.update { it.copy(imageUri = null) } }) { Text("Remove photo") }
                    }
                }

                ConnectedChoice(
                    options = OwnershipStatus.entries,
                    selected = f.status,
                    label = { it.label() },
                    icon = {
                        when (it) {
                            OwnershipStatus.OWNED -> Icons.Outlined.Watch
                            OwnershipStatus.WISHLIST -> Icons.Outlined.FavoriteBorder
                            OwnershipStatus.SOLD -> Icons.Outlined.Sell
                        }
                    },
                    onSelect = { s -> vm.update { it.copy(status = s) } },
                    modifier = Modifier.fillMaxWidth(),
                )

                SectionHeader("The watch", Modifier.padding(horizontal = 0.dp))
                Field("Brand*", f.brand, isError = state.showErrors && f.brand.isBlank()) { v -> vm.update { it.copy(brand = v) } }
                Field("Model*", f.model, isError = state.showErrors && f.model.isBlank()) { v -> vm.update { it.copy(model = v) } }
                Field("Reference number", f.reference) { v -> vm.update { it.copy(reference = v) } }
                Field("Nickname", f.nickname) { v -> vm.update { it.copy(nickname = v) } }

                if (f.status != OwnershipStatus.WISHLIST) {
                    SectionHeader("Purchase", Modifier.padding(horizontal = 0.dp))
                    Field("Price paid", f.purchasePrice, keyboard = KeyboardType.Decimal) { v -> vm.update { it.copy(purchasePrice = v) } }
                    DateField("Purchase date", f.purchaseDate) { datePickerFor = "purchase" }
                    Field("Bought from", f.purchasedFrom) { v -> vm.update { it.copy(purchasedFrom = v) } }
                    // Quick picks: the user's dealer and the shops that sell this brand. Picking one also fills in
                    // how it was bought, when the app knows the shop.
                    val shops = remember(f.brand, state.trustedShops, state.preferredDealer) {
                        Shops.forBrand(f.brand, state.trustedShops, state.preferredDealer).map { it.name }.take(6)
                    }
                    if (shops.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            shops.forEach { name ->
                                SuggestionChip(
                                    onClick = {
                                        vm.update { it.copy(purchasedFrom = name, purchaseChannel = Provenance.channelFor(name) ?: it.purchaseChannel) }
                                    },
                                    label = { Text(name) },
                                )
                            }
                        }
                    }
                    ChoiceChips("Bought through", Provenance.CHANNELS, setOfNotNull(f.purchaseChannel.ifBlank { null })) { c ->
                        vm.update { it.copy(purchaseChannel = if (it.purchaseChannel == c) "" else c) }
                    }
                    if (f.status == OwnershipStatus.SOLD) {
                        Field("Sold for", f.soldPrice, keyboard = KeyboardType.Decimal) { v -> vm.update { it.copy(soldPrice = v) } }
                    }

                    SectionHeader("Papers & authenticity", Modifier.padding(horizontal = 0.dp), subtitle = "For your records, a sale, or an insurance claim")
                    if (!state.isNew) SnapPanel(state.snap, vm, canKeep = true)
                    Field("Serial number", f.serialNumber) { v -> vm.update { it.copy(serialNumber = v) } }
                    ChoiceChips("Condition", CONDITIONS, setOfNotNull(f.condition.ifBlank { null })) { c ->
                        vm.update { it.copy(condition = if (it.condition == c) "" else c) }
                    }
                    ListItem(
                        headlineContent = { Text("Original box") },
                        trailingContent = { Switch(f.hasBox, { v -> vm.update { it.copy(hasBox = v) } }) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                    ListItem(
                        headlineContent = { Text("Papers / warranty card") },
                        supportingContent = { Text("The card or certificate the dealer stamped") },
                        trailingContent = { Switch(f.hasPapers, { v -> vm.update { it.copy(hasPapers = v) } }) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                    if (f.hasPapers) {
                        DateField("Date on the papers", f.papersDate) { datePickerFor = "papers" }
                    }
                    ChoiceChips("Certification", Provenance.CERTIFICATIONS, f.certifications) { c ->
                        vm.update { it.copy(certifications = if (c in it.certifications) it.certifications - c else it.certifications + c) }
                    }
                    ChoiceChips("Also included", Provenance.EXTRAS, f.extras) { c ->
                        vm.update { it.copy(extras = if (c in it.extras) it.extras - c else it.extras + c) }
                    }
                    DateField("Warranty until", f.warrantyUntil) { datePickerFor = "warranty" }
                    if (f.warrantyUntil != null) TextButton(onClick = { vm.update { it.copy(warrantyUntil = null) } }) { Text("Clear warranty date") }

                    SectionHeader("Service", Modifier.padding(horizontal = 0.dp), subtitle = "Get a reminder when a service is due")
                    DateField("Last serviced", f.lastServiceDate) { datePickerFor = "service" }
                    Field("Service interval (years)", f.serviceIntervalYears, keyboard = KeyboardType.Number) { v -> vm.update { it.copy(serviceIntervalYears = v.filter(Char::isDigit).take(2)) } }
                }

                SectionHeader("Notes", Modifier.padding(horizontal = 0.dp))
                OutlinedTextField(
                    value = f.notes,
                    onValueChange = { v -> vm.update { it.copy(notes = v) } },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    placeholder = { Text("Strap changes, story, accuracy…") },
                )
                Button(onClick = vm::save, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text(if (state.isNew) "Add to collection" else "Save changes") }
            }
        }
    }

    datePickerFor?.takeIf { LocalTabInView.current }?.let { which ->
        val initial = when (which) {
            "purchase" -> state.form.purchaseDate
            "warranty" -> state.form.warrantyUntil
                ?: state.form.purchaseDate?.let { CalendarDates.millisOf(CalendarDates.dayOf(it).plusYears(5)) }
            "papers" -> state.form.papersDate ?: state.form.purchaseDate
            else -> state.form.lastServiceDate
        }
        // The picker works in midnight-UTC days; stored dates are read back the same way (see CalendarDates).
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = CalendarDates.forPicker(initial ?: System.currentTimeMillis()))
        DatePickerDialog(
            onDismissRequest = { datePickerFor = null },
            confirmButton = {
                TextButton(onClick = {
                    val millis = pickerState.selectedDateMillis
                    vm.update {
                        when (which) {
                            "purchase" -> it.copy(purchaseDate = millis)
                            "warranty" -> it.copy(warrantyUntil = millis)
                            "papers" -> it.copy(papersDate = millis)
                            else -> it.copy(lastServiceDate = millis)
                        }
                    }
                    datePickerFor = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { datePickerFor = null }) { Text("Cancel") } },
        ) { DatePicker(pickerState) }
    }
}

/** A label over a wrapping row of chips; tapping a chip toggles it. */
@Composable
private fun ChoiceChips(label: String, options: List<String>, selected: Set<String>, onToggle: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o ->
                FilterChip(selected = o in selected, onClick = { onToggle(o) }, label = { Text(o) })
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, isError: Boolean = false, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = isError,
        supportingText = if (isError) ({ Text("Required") }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DateField(label: String, value: Long?, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
        Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp))
        Text("  $label: ${if (value == null) "not set" else Fmt.day(value)}", modifier = Modifier.weight(1f))
    }
}
