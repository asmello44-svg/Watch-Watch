package com.watchwatch.app.ui.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchwatch.app.BuildConfig
import com.watchwatch.app.data.news.NewsFeed
import com.watchwatch.app.data.price.ReputableSellers
import com.watchwatch.app.data.settings.AppSettings
import com.watchwatch.app.data.settings.ThemeMode
import com.watchwatch.app.di.AppContainer
import com.watchwatch.app.notifications.PushManager
import com.watchwatch.app.ui.common.ConnectedChoice
import com.watchwatch.app.ui.common.Fmt
import com.watchwatch.app.ui.common.appContainer
import com.watchwatch.app.ui.common.openUrl
import com.watchwatch.app.ui.common.readableWidth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsUiState(val settings: AppSettings = AppSettings(), val catalogCount: Int = 0, val feeds: List<Pair<NewsFeed, Boolean>> = emptyList())

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    private val s = c.settings
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 3)
    val messages: SharedFlow<String> = _messages
    val pushAvailable: Boolean get() = c.push.isAvailable

    val state: StateFlow<SettingsUiState> = combine(s.settings, c.catalog.count) { settings, count ->
        SettingsUiState(settings, count, c.news.feeds(settings))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    private fun io(block: suspend () -> Unit) = viewModelScope.launch { block() }
    private val current get() = state.value.settings

    fun theme(m: ThemeMode) = io { s.setThemeMode(m) }
    fun dynamic(v: Boolean) = io { s.setDynamicColor(v) }
    fun currency(v: String) = io { s.setCurrency(v) }
    fun priceInterval(h: Int) = io { s.setPriceInterval(h) }
    fun newsInterval(h: Int) = io { s.setNewsInterval(h) }
    fun notifyDrops(v: Boolean) = io { s.setNotifyPriceDrops(v) }
    fun notifySales(v: Boolean) = io { s.setNotifySales(v) }
    fun notifyNews(v: Boolean) = io { s.setNotifyNews(v) }
    fun notifyMyBrands(v: Boolean) = io { s.setNotifyMyBrandsOnly(v) }
    fun notifyService(v: Boolean) = io { s.setNotifyService(v) }
    fun threshold(p: Int) = io { s.setSaleThreshold(p) }
    fun reputableOnly(v: Boolean) = io { s.setReputableOnly(v) }
    fun addSeller(name: String) = io { if (name.isNotBlank()) s.setTrustedSellers(current.trustedSellers + name.trim()) }
    fun removeSeller(name: String) = io { s.setTrustedSellers(current.trustedSellers - name) }
    fun resetSellers() = io { s.setTrustedSellers(ReputableSellers.DEFAULT) }
    fun addDealer(domain: String) = io {
        val d = domain.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        if (d.contains('.')) s.setShopifyDealers(current.shopifyDealers + d)
    }
    fun removeDealer(domain: String) = io { s.setShopifyDealers(current.shopifyDealers - domain) }
    fun addKeyword(k: String) = io { if (k.isNotBlank()) s.setNewsKeywords(current.newsKeywords + k.trim()) }
    fun removeKeyword(k: String) = io { s.setNewsKeywords(current.newsKeywords - k) }
    fun saveEbay(id: String, secret: String, market: String) = io { s.setEbayCredentials(id, secret, market); _messages.emit("eBay credentials saved") }
    fun saveSerp(key: String) = io { s.setSerpApiKey(key); _messages.emit("SerpApi key saved") }
    fun saveYoutube(key: String) = io { s.setYoutubeApiKey(key); _messages.emit("YouTube key saved") }
    fun saveCatalogUrl(url: String) = io { s.setCatalogUrl(url); _messages.emit("Catalog address saved") }
    fun feedEnabled(id: String, v: Boolean) = io { s.setFeedEnabled(id, v) }
    fun removeFeed(url: String) = io { s.removeCustomFeed(url) }

    fun addFeed(url: String) = io {
        val trimmed = url.trim()
        c.news.testFeed(trimmed).fold(
            { n -> s.addCustomFeed(trimmed); _messages.emit("Added feed with $n articles") },
            { e -> _messages.emit("Not a valid feed: ${e.message}") },
        )
    }

    fun syncCatalog() = io {
        _messages.emit(
            runCatching { c.catalog.syncRemote() }.fold(
                { "Database updated: ${it.added} new, ${it.updated} updated" },
                { "Update failed: ${it.message}" },
            ),
        )
    }

    fun export(resolver: ContentResolver, uri: Uri) = io {
        val result = runCatching {
            val json = c.collection.exportJson()
            withContext(Dispatchers.IO) { resolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } }
        }
        _messages.emit(if (result.isSuccess) "Collection exported" else "Export failed: ${result.exceptionOrNull()?.message}")
    }

    fun import(resolver: ContentResolver, uri: Uri) = io {
        val result = runCatching {
            val text = withContext(Dispatchers.IO) { resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } } ?: error("Empty file")
            c.collection.importJson(text)
        }
        _messages.emit(result.fold({ "Imported $it watches" }, { "Import failed: ${it.message}" }))
    }
}

private val CURRENCIES = listOf("USD", "EUR", "GBP", "CHF", "JPY", "AUD", "CAD", "HKD", "SGD")

@Composable
fun SettingsScreen(notificationsAllowed: Boolean, onRequestNotifications: () -> Unit, onBack: () -> Unit) {
    val container = appContainer()
    val vm: SettingsViewModel = viewModel { SettingsViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { vm.export(context.contentResolver, it) } }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.import(context.contentResolver, it) } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.readableWidth(820.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Group("Appearance") {
                    ConnectedChoice(
                        options = ThemeMode.entries,
                        selected = s.themeMode,
                        label = { when (it) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" } },
                        icon = { when (it) { ThemeMode.SYSTEM -> Icons.Outlined.PhoneAndroid; ThemeMode.LIGHT -> Icons.Outlined.LightMode; ThemeMode.DARK -> Icons.Outlined.DarkMode } },
                        onSelect = vm::theme,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Toggle("Dynamic color", "Match your wallpaper (Android 12+)", s.dynamicColor, vm::dynamic)
                    Text("Currency", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CURRENCIES.forEach { cur -> FilterChip(selected = s.currency == cur, onClick = { vm.currency(cur) }, label = { Text(cur) }) }
                    }
                }

                Group("Notifications") {
                    if (!notificationsAllowed) {
                        Button(onClick = onRequestNotifications, shapes = ButtonDefaults.shapes()) { Text("Allow notifications") }
                    }
                    Toggle("Price drops & targets", null, s.notifyPriceDrops, vm::notifyDrops)
                    Toggle("Sales from reputable sellers", null, s.notifySales, vm::notifySales)
                    Toggle("Launches & news", "New releases and stories about watches you follow", s.notifyNews, vm::notifyNews)
                    Toggle("Only brands I own or want", "Skip general launch alerts", s.notifyLaunchesOnlyForMyBrands, vm::notifyMyBrands)
                    Toggle("Service reminders", null, s.notifyServiceReminders, vm::notifyService)
                    var threshold by remember(s.saleThresholdPercent) { mutableFloatStateOf(s.saleThresholdPercent.toFloat()) }
                    Text("Alert when a price drops at least ${threshold.toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    Slider(value = threshold, onValueChange = { threshold = it }, onValueChangeFinished = { vm.threshold(threshold.toInt()) }, valueRange = 1f..30f, steps = 28)
                    Text("Check prices every", style = MaterialTheme.typography.labelLarge)
                    ConnectedChoice(listOf(3, 6, 12, 24), s.priceCheckIntervalHours, { "${it} h" }, vm::priceInterval, Modifier.fillMaxWidth())
                    Text("Check news every", style = MaterialTheme.typography.labelLarge)
                    ConnectedChoice(listOf(1, 3, 6, 12), s.newsCheckIntervalHours, { "${it} h" }, vm::newsInterval, Modifier.fillMaxWidth())
                }

                Group("Price sources", "Watch Watch only alerts on offers from reputable sellers unless you turn that off.") {
                    var ebayId by remember(s.ebayClientId) { mutableStateOf(s.ebayClientId) }
                    var ebaySecret by remember(s.ebayClientSecret) { mutableStateOf(s.ebayClientSecret) }
                    var ebayMarket by remember(s.ebayMarketplace) { mutableStateOf(s.ebayMarketplace) }
                    SubHeader("eBay Browse API", if (s.hasEbay) "Connected" else "Free key from developer.ebay.com (App ID + Cert ID)")
                    SecretField("App ID (client id)", ebayId) { ebayId = it }
                    SecretField("Cert ID (client secret)", ebaySecret) { ebaySecret = it }
                    OutlinedTextField(ebayMarket, { ebayMarket = it.uppercase() }, label = { Text("Marketplace (e.g. EBAY_US, EBAY_GB, EBAY_DE)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.saveEbay(ebayId, ebaySecret, ebayMarket) }, shapes = ButtonDefaults.shapes()) { Text("Save") }
                        TextButton(onClick = { context.openUrl("https://developer.ebay.com/") }) { Text("Get a key") }
                    }
                    HorizontalDivider()
                    var serp by remember(s.serpApiKey) { mutableStateOf(s.serpApiKey) }
                    SubHeader("Google Shopping (SerpApi)", if (s.hasSerpApi) "Connected · scans sellers across the web" else "Scans offers across the web; key from serpapi.com")
                    SecretField("SerpApi key", serp) { serp = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.saveSerp(serp) }, shapes = ButtonDefaults.shapes()) { Text("Save") }
                        TextButton(onClick = { context.openUrl("https://serpapi.com/") }) { Text("Get a key") }
                    }
                    HorizontalDivider()
                    Toggle("Reputable sellers only", "Ignore unknown sellers when picking the best price and sending alerts", s.reputableOnly, vm::reputableOnly)
                    SubHeader("Trusted sellers", "Authorized dealers and established pre-owned specialists")
                    EditableChips(s.trustedSellers.sorted(), "Add seller", vm::addSeller, vm::removeSeller)
                    TextButton(onClick = vm::resetSellers) { Text("Reset to defaults") }
                    SubHeader("Your dealers (Shopify stores)", "Dealer sites running on Shopify can be searched directly")
                    EditableChips(s.shopifyDealers.sorted(), "dealer-domain.com", vm::addDealer, vm::removeDealer)
                }

                Group("Video reviews") {
                    var yt by remember(s.youtubeApiKey) { mutableStateOf(s.youtubeApiKey) }
                    SubHeader("YouTube Data API key", if (s.hasYoutube) "Connected · videos appear in the app" else "Optional: without it, reviews open in YouTube")
                    SecretField("API key", yt) { yt = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.saveYoutube(yt) }, shapes = ButtonDefaults.shapes()) { Text("Save") }
                        TextButton(onClick = { context.openUrl("https://console.cloud.google.com/apis/library/youtube.googleapis.com") }) { Text("Get a key") }
                    }
                }

                Group("News sources") {
                    state.feeds.forEach { (feed, enabled) ->
                        ListItem(
                            headlineContent = { Text(feed.name) },
                            supportingContent = { Text(feed.description, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (feed.custom) IconButton(onClick = { vm.removeFeed(feed.url) }) { Icon(Icons.Outlined.Close, "Remove feed") }
                                    Switch(enabled, { vm.feedEnabled(feed.id, it) })
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    }
                    var feedUrl by remember { mutableStateOf("") }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(feedUrl, { feedUrl = it }, label = { Text("Add RSS/Atom feed URL") }, singleLine = true, modifier = Modifier.weight(1f))
                        FilledTonalButton(onClick = { vm.addFeed(feedUrl); feedUrl = "" }, enabled = feedUrl.startsWith("http"), shapes = ButtonDefaults.shapes()) { Text("Add") }
                    }
                    SubHeader("Alert keywords", "Also notify for stories mentioning these (e.g. \"Speedmaster\", \"Watches and Wonders\")")
                    EditableChips(s.newsKeywords.sorted(), "Keyword", vm::addKeyword, vm::removeKeyword)
                }

                Group("Watch database", "${state.catalogCount} references · updated ${Fmt.relative(s.lastCatalogSync)}") {
                    var url by remember(s.catalogUrl) { mutableStateOf(s.catalogUrl) }
                    OutlinedTextField(url, { url = it }, label = { Text("Community catalog address (JSON)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.saveCatalogUrl(url) }, shapes = ButtonDefaults.shapes()) { Text("Save") }
                        OutlinedButton(onClick = vm::syncCatalog, shapes = ButtonDefaults.shapes()) { Text("Update now") }
                    }
                }

                Group("Push notifications") {
                    if (vm.pushAvailable) {
                        Text("Firebase Cloud Messaging is active. Topics: ${PushManager.TOPICS.joinToString()}.", style = MaterialTheme.typography.bodyMedium)
                        if (s.fcmToken.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Device token: ${s.fcmToken.take(18)}…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                IconButton(onClick = { clipboard.setText(AnnotatedString(s.fcmToken)) }) { Icon(Icons.Outlined.ContentCopy, "Copy token") }
                            }
                        }
                    } else {
                        Text(
                            "Alerts are generated on this device by background checks. To also receive server push (FCM), build the app with your Firebase project's google-services.json (see README).",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                Group("Your data") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { exportLauncher.launch("watch-collection.json") }, shapes = ButtonDefaults.shapes()) { Text("Export collection") }
                        OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) }, shapes = ButtonDefaults.shapes()) { Text("Import") }
                    }
                    Text("API keys stay on this device and are excluded from cloud backups.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Text(
                    "Watch Watch ${BuildConfig.VERSION_NAME} · Prices, reviews and news belong to their publishers; specs from manufacturers' public pages.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun Group(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            content()
        }
    }
}

@Composable
private fun SubHeader(title: String, subtitle: String?) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun Toggle(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked, onChange) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun SecretField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun EditableChips(values: List<String>, placeholder: String, onAdd: (String) -> Unit, onRemove: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEach { v ->
            InputChip(selected = false, onClick = { onRemove(v) }, label = { Text(v) }, trailingIcon = { Icon(Icons.Outlined.Close, "Remove $v", Modifier.size(16.dp)) })
        }
    }
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(text, { text = it }, label = { Text(placeholder) }, singleLine = true, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = { onAdd(text); text = "" }, enabled = text.isNotBlank(), shapes = ButtonDefaults.shapes()) { Text("Add") }
    }
}
