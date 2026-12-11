package com.watchwatcher.app.ui.profile

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import com.watchwatcher.app.BuildConfig
import com.watchwatcher.app.Features
import com.watchwatcher.app.data.report.ReportData
import com.watchwatcher.app.data.report.ReportText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import com.watchwatcher.app.data.collection.CollectionStats
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.data.settings.AppSettings
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.ContentCard
import com.watchwatcher.app.ui.common.PreferredDealerCard
import com.watchwatcher.app.ui.common.PreferredDealerSheet
import com.watchwatcher.app.ui.common.StatTile
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.colorfulTopBarColors
import com.watchwatcher.app.ui.common.headerBrush
import com.watchwatcher.app.ui.common.readableWidth
import com.watchwatcher.app.ui.settings.GoogleAccountContent
import com.watchwatcher.app.ui.settings.GoogleAccountController
import com.watchwatcher.app.ui.settings.GoogleSignInHost
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfileUiState(
    val loaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val stats: CollectionStats = CollectionStats(),
    /** Watches whose prices are being followed. */
    val tracked: Int = 0,
)

class ProfileViewModel(private val c: AppContainer) : ViewModel() {
    // Channels keep a result made while the screen was away (another tab) until it comes back.
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()
    val google = GoogleAccountController(c, viewModelScope) { _messages.send(it) }

    val state: StateFlow<ProfileUiState> = combine(c.settings.settings, c.collection.snapshot, c.prices.trackers) { settings, snapshot, trackers ->
        ProfileUiState(true, settings, snapshot.stats, trackers.count { it.enabled })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    fun preferredDealer(dealer: String) = viewModelScope.launch { c.settings.setPreferredDealer(dealer) }

    private val _reportBusy = MutableStateFlow(false)
    val reportBusy: StateFlow<Boolean> = _reportBusy
    private val _shareReport = Channel<Uri>(Channel.CONFLATED)
    val shareReport: Flow<Uri> = _shareReport.receiveAsFlow()

    fun shareReport() = viewModelScope.launch { makeReport { _shareReport.send(c.report.writeForSharing(it)) } }

    fun saveReport(uri: Uri) = viewModelScope.launch {
        makeReport {
            c.report.writeTo(uri, it)
            _messages.send("Saved your collection record")
        }
    }

    private suspend fun makeReport(deliver: suspend (ReportData) -> Unit) {
        if (_reportBusy.value) return
        _reportBusy.value = true
        try {
            deliver(c.report.data(c.settings.current().currency))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _messages.send("Couldn't make the report" + (e.message?.let { ": $it" } ?: ""))
        } finally {
            _reportBusy.value = false
        }
    }
}

@Composable
fun ProfileScreen(
    onOpenCollection: () -> Unit,
    onOpenWanted: () -> Unit,
    onOpenPrices: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val container = appContainer()
    val vm: ProfileViewModel = viewModel { ProfileViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings
    val busy by vm.google.busy.collectAsStateWithLifecycle()
    val choice by vm.google.choice.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pickDealer by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    val context = LocalContext.current
    val reportBusy by vm.reportBusy.collectAsStateWithLifecycle()
    val saveReport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) vm.saveReport(uri)
    }
    LaunchedEffect(Unit) {
        vm.shareReport.collect { uri ->
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, ReportText.TITLE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(Intent.createChooser(send, "Share your collection record")) }
                .onFailure { snackbar.showSnackbar("No app on this device can share a PDF") }
        }
    }
    if (Features.googleSignIn) GoogleSignInHost(vm.google) { snackbar.showSnackbar("Couldn't open Google sign-in on this device") }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                colors = colorfulTopBarColors(),
                modifier = Modifier.background(headerBrush()),
                title = { Text("Profile") },
                subtitle = {
                    Text(
                        when {
                            s.googleEmail.isNotBlank() -> s.googleName.ifBlank { s.googleEmail }
                            Features.googleSignIn -> "Your watches, your dealer, your backup"
                            else -> "Your watches and your dealer"
                        },
                    )
                },
                actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Settings") } },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.readableWidth(820.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ContentCard {
                    Identity(s)
                    Spacer(Modifier.size(12.dp))
                    if (Features.googleSignIn) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            GoogleAccountContent(s, busy, choice, vm.google, showIdentity = false)
                        }
                    }
                }

                Text("Your watches", style = MaterialTheme.typography.titleLargeEmphasized)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 2,
                ) {
                    val stats = state.stats
                    StatTile("Owned", "${stats.ownedCount}", Modifier.weight(1f), supporting = brandsLine(stats), container = MaterialTheme.colorScheme.primaryContainer)
                    StatTile(
                        "Estimated value",
                        Money.format(stats.estimatedValue, s.currency),
                        Modifier.weight(1f),
                        supporting = stats.gainPercent?.let { "%+.1f%% on what you paid".format(it) },
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                    )
                    StatTile("Wanted", "${stats.wishlistCount}", Modifier.weight(1f))
                    StatTile("Prices followed", "${state.tracked}", Modifier.weight(1f), supporting = "Alerts at ${s.saleThresholdPercent}% off or more")
                }
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column {
                        Link("My collection", "Every watch you own, with wear and service history", onOpenCollection)
                        Link("Wanted", "Watches you'd like to own, and their best prices", onOpenWanted)
                        Link("Prices", "Price tracking and alerts", onOpenPrices)
                    }
                }
                InsuranceReportCard(
                    owned = state.stats.ownedCount,
                    busy = reportBusy,
                    onShare = vm::shareReport,
                    onSave = { saveReport.launch(ReportText.fileName(System.currentTimeMillis())) },
                )

                Text("Where you buy", style = MaterialTheme.typography.titleLargeEmphasized)
                PreferredDealerCard(s.dealer, onChange = { pickDealer = true })

                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Link("Settings", "Theme and colors, notifications, shops, news sources", onOpenSettings)
                }
                Text(
                    "Watch-Watcher ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.size(24.dp))
            }
        }
    }

    if (pickDealer) {
        PreferredDealerSheet(
            current = s.dealer,
            trusted = s.trustedSellers,
            onPick = { vm.preferredDealer(it); pickDealer = false },
            onDismiss = { pickDealer = false },
        )
    }
}

private fun brandsLine(stats: CollectionStats): String? = when (val n = stats.brands.size) {
    0 -> null
    1 -> "1 brand"
    else -> "$n brands"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Identity(s: AppSettings) {
    val signedIn = s.googleEmail.isNotBlank()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            Modifier.size(72.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            if (signedIn) {
                Text(
                    s.googleName.ifBlank { s.googleEmail }.take(1).uppercase(),
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                Icon(Icons.Outlined.Person, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
        Column(Modifier.weight(1f).widthIn(min = 0.dp)) {
            Text(
                when {
                    signedIn -> s.googleName.ifBlank { s.googleEmail.substringBefore('@') }
                    Features.googleSignIn -> "Not signed in"
                    else -> "On this device"
                },
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    signedIn -> s.googleEmail
                    Features.googleSignIn -> "Your watches are saved on this device"
                    else -> "Saved on this phone and in its Android backup"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Link(title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
