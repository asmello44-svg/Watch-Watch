package com.watchwatcher.app.ui.importer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchwatcher.app.data.net.LinkOnlyException
import com.watchwatcher.app.data.catalog.CatalogWatchDto
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.data.specs.ExtractedProduct
import com.watchwatcher.app.data.specs.Manufacturers
import com.watchwatcher.app.data.specs.ManufacturerSpecsService
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.ContentCard
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.MessageCard
import com.watchwatcher.app.ui.common.SpecRow
import com.watchwatcher.app.ui.common.WatchArt
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.readableWidth
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ImportUiState(
    val url: String = "",
    val loading: Boolean = false,
    val product: ExtractedProduct? = null,
    val brand: String = "",
    val model: String = "",
    val reference: String = "",
    val error: String? = null,
)

sealed interface ImportEvent {
    data class OpenWatch(val catalogId: String) : ImportEvent
    data class OpenItem(val itemId: Long) : ImportEvent
    data class OpenTracker(val trackerId: Long) : ImportEvent
}

class ImportViewModel(private val c: AppContainer, initialUrl: String) : ViewModel() {
    private val _state = MutableStateFlow(ImportUiState(url = initialUrl))
    val state: StateFlow<ImportUiState> = _state
    private val _events = MutableSharedFlow<ImportEvent>(extraBufferCapacity = 2)
    val events: SharedFlow<ImportEvent> = _events

    init { if (initialUrl.isNotBlank()) fetch() }

    fun setUrl(v: String) = _state.update { it.copy(url = v) }
    fun setBrand(v: String) = _state.update { it.copy(brand = v) }
    fun setModel(v: String) = _state.update { it.copy(model = v) }
    fun setReference(v: String) = _state.update { it.copy(reference = v) }

    fun fetch() = viewModelScope.launch {
        val url = ManufacturerSpecsService.firstUrlIn(_state.value.url) ?: run {
            _state.update { it.copy(error = "That doesn't look like a web address.") }
            return@launch
        }
        _state.update { it.copy(url = url, loading = true, error = null, product = null) }
        val result = runCatching { c.specs.fetchProduct(url) }
        result.onSuccess { p ->
            val brand = p.brand?.takeIf { it.length < 40 } ?: Manufacturers.forUrl(url)?.brand ?: ""
            val model = p.name?.let { n -> if (brand.isNotBlank()) n.replace(Regex("^" + Regex.escape(brand) + "\\s*", RegexOption.IGNORE_CASE), "") else n }?.take(80) ?: ""
            _state.update {
                it.copy(loading = false, product = p, brand = brand, model = model, reference = p.mpn ?: p.sku ?: "",
                    error = if (!p.hasUsefulData) "We couldn't find product details on that page. You can still fill them in below." else null)
            }
        }.onFailure { e ->
            _state.update { it.copy(loading = false, error = if (e is LinkOnlyException) e.message else "Couldn't load the page: ${e.message}") }
        }
    }

    private suspend fun saveToCatalog(): String? {
        val s = _state.value
        val p = s.product ?: return null
        if (s.brand.isBlank() || s.model.isBlank()) {
            _state.update { it.copy(error = "Brand and model are required.") }
            return null
        }
        val id = c.catalog.addCustom(CatalogWatchDto(brand = s.brand.trim(), model = s.model.trim(), reference = s.reference.trim(), imageUrl = p.imageUrl))
        val isManufacturer = Manufacturers.forUrl(s.url) != null
        if (isManufacturer) c.catalog.applyManufacturerData(id, p, s.url)
        return id
    }

    fun addToDatabase() = viewModelScope.launch { saveToCatalog()?.let { _events.emit(ImportEvent.OpenWatch(it)) } }

    fun addToCollection(status: OwnershipStatus) = viewModelScope.launch {
        val id = saveToCatalog() ?: return@launch
        val watch = c.catalog.get(id) ?: return@launch
        val itemId = c.collection.addFromCatalog(watch, status)
        if (status == OwnershipStatus.WISHLIST) c.trackWanted(itemId)
        _events.emit(ImportEvent.OpenItem(itemId))
    }

    fun trackListing() = viewModelScope.launch {
        val s = _state.value
        val catalogId = saveToCatalog()
        val trackerId = c.prices.createTracker(s.brand.trim(), s.model.trim(), s.reference.trim(), catalogId = catalogId, trackedUrls = listOf(s.url))
        _events.emit(ImportEvent.OpenTracker(trackerId))
        runCatching { c.prices.refresh(trackerId) }
    }
}

@Composable
fun ImportScreen(
    initialUrl: String,
    onBack: () -> Unit,
    onOpenWatch: (String) -> Unit,
    onOpenItem: (Long) -> Unit,
    onOpenTracker: (Long) -> Unit,
) {
    val container = appContainer()
    val vm: ImportViewModel = viewModel { ImportViewModel(container, initialUrl) }
    val state by vm.state.collectAsStateWithLifecycle()
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is ImportEvent.OpenWatch -> onOpenWatch(e.catalogId)
                is ImportEvent.OpenItem -> onOpenItem(e.itemId)
                is ImportEvent.OpenTracker -> onOpenTracker(e.trackerId)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import from a link") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        // imePadding: the keyboard shrinks the scrolling area, so the field being typed in scrolls
        // into view above it instead of staying hidden behind it.
        Box(Modifier.padding(padding).fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.readableWidth(760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Paste a watch page from the manufacturer's website or a retailer. Specs come from the page's structured data; a retailer page can also be price-tracked. Tip: in your browser, use Share → Watch-Watcher.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = state.url,
                    onValueChange = vm::setUrl,
                    label = { Text("Page address") },
                    leadingIcon = { Icon(Icons.Outlined.Link, null) },
                    trailingIcon = {
                        IconButton(onClick = { clipboard.getText()?.text?.let(vm::setUrl) }) { Icon(Icons.Outlined.ContentPaste, "Paste") }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { vm.fetch() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { vm.fetch() }, enabled = !state.loading && state.url.isNotBlank(), shapes = ButtonDefaults.shapes()) { Text("Read page") }
                if (state.loading) LoadingBlock(label = "Reading the page…")
                state.error?.let { MessageCard(it) }
                state.product?.let { p -> ProductPreview(state, p, vm) }
            }
        }
    }
}

@Composable
private fun ProductPreview(state: ImportUiState, p: ExtractedProduct, vm: ImportViewModel) {
    ContentCard {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            WatchArt(state.brand.ifBlank { "?" }, p.imageUrl, Modifier.size(120.dp), shape = MaterialTheme.shapes.extraLarge, contentScale = ContentScale.Fit)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(p.name ?: "Untitled page", style = MaterialTheme.typography.titleMediumEmphasized)
                p.price?.let { Text(Money.format(it, p.currency ?: "USD"), style = MaterialTheme.typography.titleLarge) }
                p.availability?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("${p.specs.size} specifications found", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    OutlinedTextField(state.brand, vm::setBrand, label = { Text("Brand") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(state.model, vm::setModel, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(state.reference, vm::setReference, label = { Text("Reference") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    val n = p.normalized
    ContentCard {
        SpecRow("Case diameter", Fmt.mm(n.caseDiameterMm))
        SpecRow("Thickness", Fmt.mm(n.caseThicknessMm))
        SpecRow("Water resistance", Fmt.waterResistance(n.waterResistanceM))
        SpecRow("Movement", n.movement)
        SpecRow("Winding", n.movementType)
        SpecRow("Power reserve", Fmt.hours(n.powerReserveHours))
        SpecRow("Frequency", Fmt.vph(n.frequencyVph))
        SpecRow("Case material", n.caseMaterial)
        SpecRow("Crystal", n.crystal)
        SpecRow("Dial", n.dialColor)
        SpecRow("Bracelet / strap", n.bracelet)
        if (listOf(n.caseDiameterMm, n.waterResistanceM, n.movement).all { it == null }) {
            Text("No structured specs on this page.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { vm.addToCollection(OwnershipStatus.OWNED) }, shapes = ButtonDefaults.shapes()) { Text("Add to collection") }
        FilledTonalButton(onClick = { vm.addToCollection(OwnershipStatus.WISHLIST) }, shapes = ButtonDefaults.shapes()) { Text("Wanted") }
        if (p.price != null) OutlinedButton(onClick = vm::trackListing, shapes = ButtonDefaults.shapes()) { Text("Track this listing's price") }
        OutlinedButton(onClick = vm::addToDatabase, shapes = ButtonDefaults.shapes()) { Text("Save to database") }
    }
    Spacer(Modifier.size(24.dp))
}
