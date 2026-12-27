package com.watchwatcher.app.ui.navigation

import com.watchwatcher.app.ui.share.SharingHost
import com.watchwatcher.app.ui.share.Sharing
import com.watchwatcher.app.ui.share.FriendsScreen
import com.watchwatcher.app.ui.share.FriendScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.fillMaxSize
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.MutableIntState
import androidx.navigation.NavOptionsBuilder
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.runtime.Stable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.window.core.layout.WindowSizeClass
import com.watchwatcher.app.notifications.DeepLink
import com.watchwatcher.app.ui.compare.CompareScreen
import com.watchwatcher.app.ui.collection.CollectionScreen
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.openUrl
import com.watchwatcher.app.ui.detail.WatchDetailScreen
import com.watchwatcher.app.ui.discover.DiscoverScreen
import com.watchwatcher.app.ui.edit.EditItemScreen
import com.watchwatcher.app.ui.importer.ImportScreen
import com.watchwatcher.app.ui.news.NewsScreen
import com.watchwatcher.app.ui.prices.PricesScreen
import com.watchwatcher.app.ui.prices.TrackerScreen
import com.watchwatcher.app.ui.profile.ProfileScreen
import com.watchwatcher.app.ui.settings.SettingsScreen
import com.watchwatcher.app.ui.wanted.WantedScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Requests coming from outside the composition: notifications, shared links and keyboard shortcuts. */
sealed interface AppCommand {
    data class Go(val tab: TopLevel) : AppCommand
    data class Open(val link: DeepLink) : AppCommand
    data class Import(val url: String) : AppCommand
    /** Text another app shared: a watch's page, a watch's QR link or a friend's list. */
    data class Received(val text: String) : AppCommand
    data object Search : AppCommand
    data object AddWatch : AppCommand
    data object Settings : AppCommand
}

/** Marks the bottom bar and rail items, so tests can tell them apart from a screen's own tabs. */
internal const val NAV_ITEM_TAG = "navItem"

/**
 * Moves between tabs and opens screens on them. Each tab has its own history (its own NavHost), kept
 * while another tab is in view; a tab's screens exist once the tab has been shown, so work for a tab
 * that hasn't been opened yet waits until it's built.
 */
@Stable
internal class TabNavigator(
    val navs: Map<TopLevel, NavHostController>,
    private val selectedState: MutableState<TopLevel>,
    private val searchFocusState: MutableIntState,
    private val preOwnedState: MutableIntState,
    private val onSwitch: () -> Unit,
) {
    val selected: TopLevel get() = selectedState.value
    val nav: NavHostController get() = navs.getValue(selected)

    private val ready = mutableSetOf<TopLevel>()
    private val pending = mutableMapOf<TopLevel, MutableList<(NavHostController) -> Unit>>()

    fun select(tab: TopLevel) {
        // Work waiting for a tab that never got opened is dropped: it would run, unasked, whenever
        // that tab opens later (the keyboard popping up on Search, say).
        pending.keys.retainAll { it == tab }
        if (tab == selected) return
        onSwitch()
        selectedState.value = tab
    }

    /** Shows [tab] and runs [action] on its history, as soon as its screens exist. */
    fun on(tab: TopLevel, action: (NavHostController) -> Unit) {
        select(tab)
        if (tab in ready) action(navs.getValue(tab)) else pending.getOrPut(tab) { mutableListOf() } += action
    }

    /** Opens [route] on the tab in view. */
    fun open(route: Any, builder: NavOptionsBuilder.() -> Unit = {}) = on(selected) { it.navigate(route, builder) }

    /** Goes up each time the Search tab's box should take the keyboard again. */
    val searchFocus: Int get() = searchFocusState.intValue

    /**
     * The Search tab's first screen, with the search box focused. Only the box is focused: replacing
     * the screen would slide a new one in while the tab itself slides into view.
     */
    fun openSearch() = on(TopLevel.Discover) { d ->
        if (d.previousBackStackEntry != null) d.popBackStack(d.graph.startDestinationId, inclusive = false)
        searchFocusState.intValue++
    }

    /** Goes up each time the Prices tab should show the pre-owned watches on the Wanted list. */
    val preOwnedRequest: Int get() = preOwnedState.intValue

    /** The Pre-owned part of the Prices tab, from a notification. */
    fun openPreOwned() = on(TopLevel.Prices) { p ->
        if (p.previousBackStackEntry != null) p.popBackStack(p.graph.startDestinationId, inclusive = false)
        preOwnedState.intValue++
    }

    /** Back to the first screen of the tab in view, from a watch page or another screen opened on it. */
    fun toTabRoot() {
        val n = nav
        if (n.previousBackStackEntry != null) n.popBackStack(n.graph.startDestinationId, inclusive = false)
    }

    /** Called once [tab]'s NavHost has its graph: runs what was waiting for it. */
    fun built(tab: TopLevel) {
        ready += tab
        pending.remove(tab)?.forEach { it(navs.getValue(tab)) }
    }
}

@Composable
fun WatchWatcherAppUi(commands: Flow<AppCommand>) {
    val keyboard = LocalSoftwareKeyboardController.current
    val navs = TopLevel.entries.associateWith { tab -> key(tab) { rememberNavController() } }
    val selectedState = rememberSaveable { mutableStateOf(TopLevel.Collection) }
    val searchFocusState = rememberSaveable { mutableIntStateOf(0) }
    val preOwnedState = rememberSaveable { mutableIntStateOf(0) }
    // The keyboard closes when the tab changes, instead of staying up over the tab you just opened...
    val currentKeyboard by rememberUpdatedState(keyboard)
    val navigator = remember { TabNavigator(navs, selectedState, searchFocusState, preOwnedState) { currentKeyboard?.hide() } }
    // The share sheets, the code scanner and friends' lists work over any screen.
    SharingHost(navigate = { route -> navigator.open(route) }) { sharing -> AppTabs(commands, navs, navigator, sharing) }
}

@Composable
private fun AppTabs(commands: Flow<AppCommand>, navs: Map<TopLevel, NavHostController>, navigator: TabNavigator, sharing: Sharing) {
    val container = appContainer()
    val context = LocalContext.current
    // Nothing here reads the tab in view or its screens: a switch or a screen change then only
    // recomposes the bar and the tabs, not the whole app around them.

    // Notification permission, re-checked whenever the app returns to the foreground.
    var notificationsAllowed by rememberSaveable { mutableStateOf(container.notifier.canPost()) }
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notificationsAllowed = container.notifier.canPost() }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        askedOnce = true
        notificationsAllowed = container.notifier.canPost()
    }
    val requestNotifications: () -> Unit = remember(permissionLauncher, context) {
        {
            val needsRuntime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (needsRuntime && !askedOnce) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else openNotificationSettings(context)
        }
    }

    // Navigation chrome: bottom bar on phones, rail on tablets/foldables, expanded rail on large screens
    // (Googlebook / ChromeOS desktop windows). It stays on screens opened from a tab too: hiding it on
    // phones made the page jump as a watch opened or closed, and each tab keeps its own history anyway.
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val suiteType = if (adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND)) {
        NavigationSuiteType.WideNavigationRailExpanded
    } else {
        NavigationSuiteScaffoldDefaults.navigationSuiteType(adaptiveInfo)
    }

    // Keyboard shortcuts, notifications, widgets and links: screens open on the tab in view.
    LaunchedEffect(navigator) {
        commands.collect { cmd ->
            when (cmd) {
                is AppCommand.Go -> navigator.select(cmd.tab)
                AppCommand.Search -> navigator.openSearch()
                AppCommand.AddWatch -> navigator.open(EditItemRoute())
                AppCommand.Settings -> navigator.open(SettingsRoute) { launchSingleTop = true }
                is AppCommand.Import -> navigator.open(ImportRoute(cmd.url))
                is AppCommand.Received -> if (!sharing.receive(cmd.text)) navigator.open(ImportRoute())
                is AppCommand.Open -> when (val link = cmd.link) {
                    is DeepLink.Tracker -> navigator.open(TrackerRoute(link.id))
                    is DeepLink.Item -> navigator.open(WatchRoute(itemId = link.id))
                    is DeepLink.Catalog -> navigator.open(WatchRoute(catalogId = link.id))
                    is DeepLink.Url -> context.openUrl(link.url)
                    DeepLink.News -> navigator.select(TopLevel.News)
                    DeepLink.Prices -> navigator.select(TopLevel.Prices)
                    DeepLink.PreOwned -> navigator.openPreOwned()
                    DeepLink.Collection -> navigator.select(TopLevel.Collection)
                    DeepLink.Wanted -> navigator.select(TopLevel.Wanted)
                    DeepLink.Discover -> navigator.select(TopLevel.Discover)
                }
            }
        }
    }

    NavigationSuiteScaffold(
        navigationSuiteType = suiteType,
        navigationItems = {
            val selected = navigator.selected
            TopLevel.entries.forEach { tab ->
                val isSelected = tab == selected
                NavigationSuiteItem(
                    modifier = Modifier.testTag(NAV_ITEM_TAG),
                    selected = isSelected,
                    onClick = {
                        // The tab in view: from a screen inside it (a watch page), back to its first screen.
                        if (isSelected) navigator.toTabRoot() else navigator.select(tab)
                    },
                    icon = { Icon(if (isSelected) tab.selectedIcon else tab.icon, contentDescription = null) },
                    // One line, shrinking to fit: with six tabs and a large system font, "Collection"
                    // would otherwise break mid-word onto a second line.
                    label = {
                        Text(
                            tab.label,
                            maxLines = 1,
                            softWrap = false,
                            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = LocalTextStyle.current.fontSize, stepSize = 0.5.sp),
                        )
                    },
                    navigationSuiteType = suiteType,
                )
            }
        },
    ) {
        // Back steps through the tab you're in (a watch page back to the list) and, on the tab's first
        // screen, leaves the app instead of jumping to the Collection tab; reopening shows the same tab.
        // Swiping sideways on a tab moves to the neighbouring tab, in the bar's order.
        val selected = navigator.selected
        val nav = navs.getValue(selected)
        val atTabRoot by remember(nav) { nav.currentBackStackEntryFlow.map { it.isTabRoot() }.distinctUntilChanged() }
            .collectAsState(initial = nav.currentBackStackEntry?.isTabRoot() ?: true)
        val screenInView by remember(nav) { nav.currentBackStackEntryFlow.map { it.id }.distinctUntilChanged() }
            .collectAsState(initial = nav.currentBackStackEntry?.id)
        TabStack(
            selected = selected,
            // Clipped so a screen sliding out doesn't pass over the navigation rail.
            modifier = Modifier.fillMaxSize().clipToBounds(),
            // Only on a tab's first screen: not on a watch page, or the search opened from Wanted.
            swipeEnabled = atTabRoot,
            onSwipeTo = { navigator.select(it) },
            // A screen opening or closing in the tab in view: unopened tabs wait to be built.
            quietKey = screenInView,
        ) { tab ->
            val tabNav = navs.getValue(tab)
            TabNavHost(tab, tabNav, navigator, notificationsAllowed, requestNotifications)
            LaunchedEffect(tabNav) { navigator.built(tab) }
        }
    }

    OnboardingPrompt(notificationsAllowed, requestNotifications)
}

/** The first-run question about alerts. Reads the settings itself, so their changes recompose only this. */
@Composable
private fun OnboardingPrompt(notificationsAllowed: Boolean, requestNotifications: () -> Unit) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val s = settings
    if (s != null && !s.onboardingDone) {
        if (notificationsAllowed) {
            LaunchedEffect(Unit) { container.settings.setOnboardingDone() }
        } else {
            AlertDialog(
                onDismissRequest = { scope.launch { container.settings.setOnboardingDone() } },
                icon = { Icon(Icons.Outlined.NotificationsActive, null) },
                title = { Text("Never miss a deal") },
                text = {
                    Text(
                        "Watch-Watcher can alert you when a watch on your Wanted list goes on sale or drops in price at a reputable shop, " +
                            "when a new watch launches, and when a watch is due for service.",
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            requestNotifications()
                            scope.launch { container.settings.setOnboardingDone() }
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Turn on alerts") }
                },
                dismissButton = { TextButton(onClick = { scope.launch { container.settings.setOnboardingDone() } }) { Text("Not now") } },
            )
        }
    }
}

@Composable
private fun TabNavHost(
    tab: TopLevel,
    nav: NavHostController,
    navigator: TabNavigator,
    notificationsAllowed: Boolean,
    requestNotifications: () -> Unit,
) {
    // Each screen navigates only while it's the one on top (see SettledNavigation.kt).
    val openSettings: (NavBackStackEntry) -> Unit = { from -> nav.push(from, SettingsRoute) { launchSingleTop = true } }
    val back: (NavBackStackEntry) -> Unit = { from -> nav.goBack(from) }
    val root = remember { TabRoot() }
    val rootScreen: @Composable (TopLevel, NavBackStackEntry) -> Unit = { rootTab, e ->
        TabRootScreen(rootTab, tab, e, nav, navigator, notificationsAllowed, requestNotifications, openSettings)
    }

    Box(Modifier.fillMaxSize()) {
        // Every tab can open every screen (a watch from Wanted, a search from Prices); each starts on its own.
        NavHost(
            navController = nav,
            startDestination = tab.route,
            enterTransition = ScreenMotion.enter,
            exitTransition = ScreenMotion.exit,
            popEnterTransition = ScreenMotion.popEnter,
            popExitTransition = ScreenMotion.popExit,
            predictivePopEnterTransition = ScreenMotion.predictivePopEnter,
            predictivePopExitTransition = ScreenMotion.predictivePopExit,
        ) {
            // A tab's first screen is drawn by [TabRootLayer] below; here it only marks where it shows.
            composable<CollectionRoute> { e -> if (e.isTabRoot()) root.Slot() else rootScreen(TopLevel.Collection, e) }
            composable<WantedRoute> { e -> if (e.isTabRoot()) root.Slot() else rootScreen(TopLevel.Wanted, e) }
            composable<DiscoverRoute> { e -> if (e.isTabRoot()) root.Slot() else rootScreen(TopLevel.Discover, e) }
            composable<PricesRoute> { e -> if (e.isTabRoot()) root.Slot() else rootScreen(TopLevel.Prices, e) }
            composable<NewsRoute> { e -> if (e.isTabRoot()) root.Slot() else rootScreen(TopLevel.News, e) }
            composable<ProfileRoute> { e -> if (e.isTabRoot()) root.Slot() else rootScreen(TopLevel.Profile, e) }
            composable<SettingsRoute> { e ->
                SettingsScreen(notificationsAllowed = notificationsAllowed, onRequestNotifications = requestNotifications, onBack = { back(e) })
            }
            composable<WatchRoute> { e ->
                val r = e.toRoute<WatchRoute>()
                WatchDetailScreen(
                    catalogId = r.catalogId,
                    itemId = r.itemId,
                    initialTab = r.tab,
                    onBack = { back(e) },
                    onEdit = { nav.push(e, EditItemRoute(itemId = it)) },
                    onOpenItem = { id -> nav.push(e, WatchRoute(itemId = id)) { popUpTo<WatchRoute> { inclusive = true } } },
                    onOpenTracker = { nav.push(e, TrackerRoute(it)) },
                    onCompare = { key -> nav.push(e, CompareRoute(first = key)) },
                )
            }
            composable<CompareRoute> { e ->
                val r = e.toRoute<CompareRoute>()
                CompareScreen(
                    first = r.first,
                    second = r.second,
                    onBack = { back(e) },
                    onOpenWatch = { key ->
                        val id = key.substringAfter(':')
                        nav.push(e, if (key.startsWith("item:")) WatchRoute(itemId = id.toLong()) else WatchRoute(catalogId = id))
                    },
                )
            }
            composable<EditItemRoute> { e ->
                val r = e.toRoute<EditItemRoute>()
                EditItemScreen(
                    itemId = r.itemId,
                    catalogId = r.catalogId,
                    wishlist = r.wishlist,
                    prefill = r.prefill,
                    openCamera = r.snap,
                    onDone = { saved ->
                        if (saved != null && r.itemId == 0L) {
                            nav.push(e, WatchRoute(itemId = saved)) { popUpTo<EditItemRoute> { inclusive = true } }
                        } else {
                            nav.goBack(e)
                        }
                    },
                )
            }
            composable<TrackerRoute> { e ->
                val r = e.toRoute<TrackerRoute>()
                TrackerScreen(
                    trackerId = r.trackerId,
                    onBack = { back(e) },
                    onOpenWatch = { catalogId, itemId -> nav.push(e, WatchRoute(catalogId = catalogId, itemId = itemId, tab = 2)) },
                )
            }
            composable<FriendsRoute> { e ->
                FriendsScreen(onBack = { back(e) }, onOpenFriend = { nav.push(e, FriendRoute(it)) })
            }
            composable<FriendRoute> { e ->
                FriendScreen(
                    friendId = e.toRoute<FriendRoute>().friendId,
                    onBack = { back(e) },
                    onOpenWatch = { nav.push(e, WatchRoute(catalogId = it)) },
                    onSearch = { nav.push(e, DiscoverRoute(query = it)) },
                )
            }
            composable<ImportRoute> { e ->
                val r = e.toRoute<ImportRoute>()
                ImportScreen(
                    initialUrl = r.url,
                    onBack = { back(e) },
                    onOpenWatch = { nav.push(e, WatchRoute(catalogId = it)) { popUpTo<ImportRoute> { inclusive = true } } },
                    onOpenItem = { nav.push(e, WatchRoute(itemId = it)) { popUpTo<ImportRoute> { inclusive = true } } },
                    onOpenTracker = { nav.push(e, TrackerRoute(it)) { popUpTo<ImportRoute> { inclusive = true } } },
                )
            }
        }

        // Composed after the NavHost, so the tab's history already exists, and drawn beneath it.
        val first by remember(nav) { nav.currentBackStackEntryFlow.map { nav.tabRoot() }.distinctUntilChanged() }
            .collectAsState(initial = nav.tabRoot())
        first?.let { e -> key(e.id) { TabRootLayer(root, e) { rootScreen(tab, e) } } }
    }

    // The keyboard closes when a screen opens or closes within the tab in view. A screen that wants
    // it (Search, "Add to Wanted") opens it again itself.
    val keyboard = LocalSoftwareKeyboardController.current
    DisposableEffect(nav, keyboard) {
        val hide = NavController.OnDestinationChangedListener { _, _, _ -> if (navigator.selected == tab) keyboard?.hide() }
        nav.addOnDestinationChangedListener(hide)
        onDispose { nav.removeOnDestinationChangedListener(hide) }
    }
}

/**
 * A tab's first screen (Collection, Wanted, Search...). [rootTab] is the screen; [tab] the tab whose
 * history it's in: the Search screen also opens, as a picker, over Wanted and Prices.
 */
@Composable
private fun TabRootScreen(
    rootTab: TopLevel,
    tab: TopLevel,
    e: NavBackStackEntry,
    nav: NavHostController,
    navigator: TabNavigator,
    notificationsAllowed: Boolean,
    requestNotifications: () -> Unit,
    openSettings: (NavBackStackEntry) -> Unit,
) {
    when (rootTab) {
        TopLevel.Collection -> CollectionScreen(
            onOpenItem = { nav.push(e, WatchRoute(itemId = it)) },
            onAddManual = { nav.push(e, EditItemRoute()) },
            onSnap = { nav.push(e, EditItemRoute(snap = true)) },
            onSearch = { navigator.openSearch() },
            onImport = { nav.push(e, ImportRoute()) },
            onOpenSettings = { openSettings(e) },
            onEditItem = { nav.push(e, EditItemRoute(itemId = it)) },
            onCompare = { key -> nav.push(e, CompareRoute(first = key)) },
        )
        TopLevel.Wanted -> WantedScreen(
            notificationsAllowed = notificationsAllowed,
            onRequestNotifications = requestNotifications,
            onOpenItem = { id, _ -> nav.push(e, WatchRoute(itemId = id, tab = 2)) },
            onBought = { id -> nav.push(e, EditItemRoute(itemId = id)) },
            onSearch = { nav.push(e, DiscoverRoute(pickForWanted = true, focus = true)) },
            onImport = { nav.push(e, ImportRoute()) },
            onAddManual = { nav.push(e, EditItemRoute(wishlist = true)) },
            onCompare = { key -> nav.push(e, CompareRoute(first = key)) },
            onOpenSettings = { openSettings(e) },
        )
        TopLevel.Discover -> {
            val r = e.toRoute<DiscoverRoute>()
            DiscoverScreen(
                initialQuery = r.query,
                pickForTracking = r.pickForTracking,
                pickForWanted = r.pickForWanted,
                onPicked = { if (r.pickForWanted) nav.goBack(e) },
                focusSearch = r.focus,
                onOpenWatch = { nav.push(e, WatchRoute(catalogId = it)) },
                onOpenTracker = { id ->
                    nav.push(e, TrackerRoute(id)) { if (r.pickForTracking) popUpTo<DiscoverRoute> { inclusive = true } }
                },
                onAddCustom = { query -> nav.push(e, EditItemRoute(prefill = query, wishlist = r.pickForWanted)) },
                onImport = { nav.push(e, ImportRoute()) },
                onOpenSettings = { openSettings(e) },
                onEditItem = { nav.push(e, EditItemRoute(itemId = it)) },
                onCompare = { key -> nav.push(e, CompareRoute(first = key)) },
                // Only the Search tab's own first screen answers "Search" from elsewhere.
                focusRequest = if (tab == TopLevel.Discover && !r.pickForWanted && !r.pickForTracking) navigator.searchFocus else 0,
            )
        }
        TopLevel.Prices -> PricesScreen(
            notificationsAllowed = notificationsAllowed,
            onRequestNotifications = requestNotifications,
            onOpenTracker = { nav.push(e, TrackerRoute(it)) },
            onTrackNew = { nav.push(e, DiscoverRoute(pickForTracking = true, focus = true)) },
            onOpenSettings = { openSettings(e) },
            onLookUp = { nav.push(e, DiscoverRoute(query = it)) },
            preOwnedRequest = navigator.preOwnedRequest,
        )
        TopLevel.News -> NewsScreen(onOpenSettings = { openSettings(e) })
        TopLevel.Profile -> ProfileScreen(
            onOpenCollection = { navigator.select(TopLevel.Collection) },
            onOpenWanted = { navigator.select(TopLevel.Wanted) },
            onOpenPrices = { navigator.select(TopLevel.Prices) },
            onOpenFriends = { nav.push(e, FriendsRoute) },
            onOpenSettings = { openSettings(e) },
        )
    }
}

/**
 * Whether this is its tab's first screen. A tab's first screen is only ever at the bottom of its
 * history (Search opens over Wanted or Prices, but never over itself).
 */
private fun NavBackStackEntry.isTabRoot(): Boolean = destination.id == destination.parent?.startDestinationId

/** The tab's first screen, once its history exists. */
private fun NavHostController.tabRoot(): NavBackStackEntry? =
    runCatching { getBackStackEntry(graph.startDestinationId) }.getOrNull()

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
