package com.watchwatcher.app.ui.settings

import kotlinx.coroutines.flow.flowOn
import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.watchwatcher.app.BuildConfig
import com.watchwatcher.app.Features
import com.watchwatcher.app.data.backup.Connected
import com.watchwatcher.app.data.catalog.NewReleaseFinder
import com.watchwatcher.app.data.news.NewsFeed
import com.watchwatcher.app.data.price.ShopType
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.settings.AppPalette
import com.watchwatcher.app.data.settings.AppSettings
import com.watchwatcher.app.data.settings.ColorStyle
import com.watchwatcher.app.data.settings.ThemeMode
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.notifications.PushManager
import com.watchwatcher.app.ui.common.ConnectedChoice
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.PreferredDealerCard
import com.watchwatcher.app.ui.common.PreferredDealerSheet
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.openUrl
import com.watchwatcher.app.ui.common.readableWidth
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

    val google = GoogleAccountController(c, viewModelScope) { _messages.emit(it) }
    val pushAvailable: Boolean get() = c.push.isAvailable

    val state: StateFlow<SettingsUiState> = combine(s.settings, c.catalog.count) { settings, count ->
        SettingsUiState(settings, count, c.news.feeds(settings))
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    private fun io(block: suspend () -> Unit) = viewModelScope.launch { block() }
    private val current get() = state.value.settings

    fun theme(m: ThemeMode) = io { s.setThemeMode(m) }
    fun palette(v: AppPalette) = io { s.setPalette(v) }
    fun colorStyle(v: ColorStyle) = io { s.setColorStyle(v) }
    fun currency(v: String) = io { s.setCurrency(v) }
    fun priceInterval(h: Int) = io { s.setPriceInterval(h) }
    fun newsInterval(h: Int) = io { s.setNewsInterval(h) }
    fun notifyDrops(v: Boolean) = io { s.setNotifyPriceDrops(v) }
    fun notifySales(v: Boolean) = io { s.setNotifySales(v) }
    fun notifyNews(v: Boolean) = io { s.setNotifyNews(v) }
    fun notifyMyBrands(v: Boolean) = io { s.setNotifyMyBrandsOnly(v) }
    fun notifyService(v: Boolean) = io { s.setNotifyService(v) }
    fun threshold(p: Int) = io { s.setSaleThreshold(p) }
    fun setShopTrusted(name: String, trusted: Boolean) = io {
        s.setTrustedSellers(if (trusted) current.trustedSellers + name else current.trustedSellers - name)
    }
    /** Adds a shop by name or website. Websites are also searched directly when they run on Shopify. */
    fun addShop(input: String) = io {
        val text = input.trim()
        if (text.isBlank()) return@io
        if (Shops.isMarketplace(text, if (text.contains('.')) "https://${text.removePrefix("https://").removePrefix("http://")}" else null)) {
            _messages.emit("Marketplaces aren't supported. Add the shop's own website instead.")
            return@io
        }
        val domain = text.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/').takeIf { it.contains('.') && !it.contains(' ') }
        s.setTrustedSellers(current.trustedSellers + (domain ?: text))
        if (domain != null) s.setShopSites(current.shopSites + domain)
        _messages.emit("Added $text to your shops")
    }
    fun removeShop(entry: String) = io {
        s.setTrustedSellers(current.trustedSellers - entry)
        s.setShopSites(current.shopSites - entry)
    }
    fun resetShops() = io { s.resetShops() }
    fun preferredDealer(dealer: String) = io { s.setPreferredDealer(dealer) }
    fun addKeyword(k: String) = io { if (k.isNotBlank()) s.setNewsKeywords(current.newsKeywords + k.trim()) }
    fun removeKeyword(k: String) = io { s.setNewsKeywords(current.newsKeywords - k) }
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
                { if (it.added + it.updated == 0) "Your watch database is up to date" else "Database updated: ${it.added} new, ${it.updated} updated" },
                { it.message ?: "Couldn't update the watch database" },
            ),
        )
    }

    fun autoAddReleases(v: Boolean) = io { s.setAutoAddReleases(v) }

    /** Checks the brands' stores right away, as the daily background check does. */
    fun checkReleases() = io {
        val firstTime = s.releaseMarks().isEmpty()
        _messages.emit(
            runCatching { c.releases.check() }.fold(
                { added ->
                    when {
                        added.size == 1 -> "Added ${added.first().brand} ${added.first().model}"
                        added.isNotEmpty() -> "Added ${added.size} new watches"
                        firstTime -> "Ready: watches the brands release from now on will be added"
                        else -> "No new releases since the last check"
                    }
                },
                { "Couldn't reach the brands' stores. Try again later." },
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
    val googleBusy by vm.google.busy.collectAsStateWithLifecycle()
    val backupChoice by vm.google.choice.collectAsStateWithLifecycle()
    GoogleSignInHost(vm.google) { snackbar.showSnackbar("Couldn't open Google sign-in on this device") }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        // imePadding: the keyboard shrinks the scrolling area, so the field being typed in scrolls
        // into view above it instead of staying hidden behind it.
        Box(Modifier.padding(padding).fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.readableWidth(820.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (Features.googleSignIn) {
                    Group("Google account") {
                        GoogleAccountContent(s, googleBusy, backupChoice, vm.google)
                    }
                }

                Group("Appearance") {
                    ConnectedChoice(
                        options = ThemeMode.entries,
                        selected = s.themeMode,
                        label = { when (it) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" } },
                        icon = { when (it) { ThemeMode.SYSTEM -> Icons.Outlined.PhoneAndroid; ThemeMode.LIGHT -> Icons.Outlined.LightMode; ThemeMode.DARK -> Icons.Outlined.DarkMode } },
                        onSelect = vm::theme,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val dark = when (s.themeMode) {
                        ThemeMode.SYSTEM -> isSystemInDarkTheme()
                        ThemeMode.LIGHT -> false
                        ThemeMode.DARK -> true
                    }
                    ColorPickers(s.palette, s.colorStyle, dark, vm::palette, vm::colorStyle)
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
                    Toggle("Sales at reputable shops", "Brand boutiques, your dealer and the other shops below", s.notifySales, vm::notifySales)
                    Toggle("Launches & news", "New releases and stories about watches you follow", s.notifyNews, vm::notifyNews)
                    Toggle("Only brands I own or want", "Skip general launch alerts", s.notifyLaunchesOnlyForMyBrands, vm::notifyMyBrands)
                    Toggle("Service & warranty reminders", null, s.notifyServiceReminders, vm::notifyService)
                    var threshold by remember(s.saleThresholdPercent) { mutableFloatStateOf(s.saleThresholdPercent.toFloat()) }
                    Text("Alert when a price drops at least ${threshold.toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    Slider(value = threshold, onValueChange = { threshold = it }, onValueChangeFinished = { vm.threshold(threshold.toInt()) }, valueRange = 1f..30f, steps = 28)
                    Text("Check prices every", style = MaterialTheme.typography.labelLarge)
                    ConnectedChoice(listOf(3, 6, 12, 24), s.priceCheckIntervalHours, { "${it} h" }, vm::priceInterval, Modifier.fillMaxWidth())
                    Text("Check news every", style = MaterialTheme.typography.labelLarge)
                    ConnectedChoice(listOf(1, 3, 6, 12), s.newsCheckIntervalHours, { "${it} h" }, vm::newsInterval, Modifier.fillMaxWidth())
                }

                Group(
                    "Shops",
                    "Prices and alerts come only from reputable businesses: brand boutiques, authorized dealers and established pre-owned dealers. Marketplaces such as eBay and Chrono24 are never used.",
                ) {
                    var pickDealer by rememberSaveable { mutableStateOf(false) }
                    PreferredDealerCard(s.dealer, onChange = { pickDealer = true })
                    if (pickDealer) {
                        PreferredDealerSheet(s.dealer, s.trustedSellers, onPick = { vm.preferredDealer(it); pickDealer = false }, onDismiss = { pickDealer = false })
                    }
                    ShopType.entries.forEach { type ->
                        val shops = Shops.all.filter { it.type == type }
                        if (shops.isNotEmpty()) {
                            Text(type.label + "s", style = MaterialTheme.typography.labelLarge)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                shops.forEach { shop ->
                                    val on = Shops.isTrusted(shop, s.trustedSellers)
                                    FilterChip(selected = on, onClick = { vm.setShopTrusted(shop.name, !on) }, label = { Text(shop.name) })
                                }
                            }
                        }
                    }
                    val custom = s.trustedSellers.filter { name -> Shops.all.none { it.name == name } }.sorted()
                    SubHeader("Your own shops", "Add a local jeweler by name or website. Websites on Shopify are searched for prices directly.")
                    EditableChips(custom, "Shop name or website", vm::addShop, vm::removeShop)
                    TextButton(onClick = vm::resetShops) { Text("Reset shop list") }
                    HorizontalDivider()
                    var serp by remember(s.serpApiKey) { mutableStateOf(s.serpApiKey) }
                    SubHeader(
                        "Google Shopping (optional)",
                        if (s.hasSerpApi) "Connected · results limited to the shops above" else "Finds prices on more shop websites through SerpApi (serpapi.com). Results are limited to the shops above.",
                    )
                    SecretField("SerpApi key", serp) { serp = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.saveSerp(serp) }, shapes = ButtonDefaults.shapes()) { Text("Save") }
                        TextButton(onClick = { context.openUrl("https://serpapi.com/") }) { Text("Get a key") }
                    }
                }

                Group("Video reviews") {
                    var yt by remember(s.youtubeApiKey) { mutableStateOf(s.youtubeApiKey) }
                    SubHeader("YouTube Data API key", if (s.hasYoutube) "Connected · videos appear in the app" else "Optional: without it, reviews open in YouTube")
                    SecretField("API key", yt) { yt = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.saveYoutube(yt) }, shapes = ButtonDefaults.shapes()) { Text("Save") }
                        TextButton(onClick = { context.openUrl("https://console.cloud.google.com/apis/library/youtube.googleapis.com") }) { Text("Get a key") }
                    }
                    // YouTube's API terms: say the app uses YouTube API Services and link YouTube's terms and Google's privacy policy.
                    Text(
                        "Video search uses YouTube API Services. By using it you agree to the YouTube Terms of Service, and Google's Privacy Policy covers what YouTube receives.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { context.openUrl("https://www.youtube.com/t/terms") }) { Text("YouTube Terms of Service") }
                        TextButton(onClick = { context.openUrl("https://policies.google.com/privacy") }) { Text("Google Privacy Policy") }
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
                    var feedUrl by rememberSaveable { mutableStateOf("") }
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
                    Toggle(
                        "Add new releases automatically",
                        "Checks ${NewReleaseFinder.brandStores().size} brands' own stores once a day · " +
                            if (s.lastReleaseCheck > 0) "last checked ${Fmt.relative(s.lastReleaseCheck)}" else "not checked yet",
                        s.autoAddReleases,
                        vm::autoAddReleases,
                    )
                    OutlinedButton(onClick = vm::checkReleases, shapes = ButtonDefaults.shapes()) { Text("Check for new releases") }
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
                    Text(if (Features.googleSignIn) "API keys stay on this device and are left out of backups, including your Google backup." else "API keys stay on this device and are left out of backups.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                var licenses by rememberSaveable { mutableStateOf(false) }
                Group("About") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { licenses = true }, shapes = ButtonDefaults.shapes()) { Text("Open-source licenses") }
                        TextButton(onClick = { context.openUrl(PRIVACY_POLICY_URL) }) { Text("Privacy policy") }
                    }
                }
                if (licenses) OpenSourceLicensesDialog { licenses = false }

                Text(
                    "Watch-Watcher ${BuildConfig.VERSION_NAME} · ${Features.INDEPENDENCE_NOTE} Specs come from manufacturers' public pages.",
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
    var text by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(text, { text = it }, label = { Text(placeholder) }, singleLine = true, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = { onAdd(text); text = "" }, enabled = text.isNotBlank(), shapes = ButtonDefaults.shapes()) { Text("Add") }
    }
}

/** Where the privacy policy is published (it has to be public for Google Play). */
const val PRIVACY_POLICY_URL = "https://github.com/asmello44-svg/Watch-Watch/blob/main/docs/privacy-policy.md"
