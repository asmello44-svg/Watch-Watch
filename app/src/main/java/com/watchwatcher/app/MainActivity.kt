package com.watchwatcher.app

import android.app.UiModeManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.watchwatcher.app.data.settings.ThemeMode
import com.watchwatcher.app.data.specs.ManufacturerSpecsService
import com.watchwatcher.app.notifications.DeepLink
import com.watchwatcher.app.ui.common.openUrl
import com.watchwatcher.app.ui.navigation.AppCommand
import com.watchwatcher.app.ui.navigation.TopLevel
import com.watchwatcher.app.ui.navigation.WatchWatcherAppUi
import com.watchwatcher.app.ui.theme.WatchWatcherTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

class MainActivity : ComponentActivity() {

    /** Buffered so a notification tap or shared link that launches the app waits for the UI. */
    private val commands = Channel<AppCommand>(Channel.UNLIMITED)
    private var settingsLoaded = false
    private var backingUp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // Hold the splash until the theme preference is known, but never longer than ~600 ms.
        val splashStart = System.nanoTime()
        installSplashScreen().setKeepOnScreenCondition { !settingsLoaded && System.nanoTime() - splashStart < 600_000_000L }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)

        val container = (application as WatchWatcherApp).container
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val s = settings ?: return@setContent
            SideEffect {
                settingsLoaded = true
                backingUp = Features.googleSignIn && s.googleEmail.isNotBlank()
            }
            val dark = when (s.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DisposableEffect(s.themeMode) {
                // Tell Android the app's own choice too (Android 12+), so the splash screen at the next
                // launch is already light or dark to match, instead of flashing the phone's mode first.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
                        when (s.themeMode) {
                            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                        },
                    )
                }
                onDispose {}
            }
            DisposableEffect(dark) {
                // The status and navigation bar icons follow the app's own Light/Dark choice, not only
                // the phone's: with the app dark on a light phone they were dark icons on a dark page.
                // The window behind the app matches too, so nothing light shows through on a dark page.
                val bars = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark }
                enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }, navigationBarStyle = bars)
                window.setBackgroundDrawable(ColorDrawable(if (dark) DARK_WINDOW else LIGHT_WINDOW))
                onDispose {}
            }
            WatchWatcherTheme(themeMode = s.themeMode, palette = s.palette, colorStyle = s.colorStyle) {
                WatchWatcherAppUi(commands.receiveAsFlow())
            }
        }
    }

    private companion object {
        // The scrims Android puts behind three-button navigation, as enableEdgeToEdge() uses by default.
        val LIGHT_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)
        // The splash screen's colors (values/colors.xml and values-night/colors.xml).
        val LIGHT_WINDOW = Color.rgb(0xF5, 0xFB, 0xF8)
        val DARK_WINDOW = Color.rgb(0x0E, 0x15, 0x13)
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app is a natural moment to save changes to the user's Google backup.
        if (backingUp && !isChangingConfigurations) (application as WatchWatcherApp).container.scheduler.backUpSoon()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            // "Share" a product page from a browser or retailer app -> import it.
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            commands.trySend(AppCommand.Import(ManufacturerSpecsService.firstUrlIn(text).orEmpty()))
            return
        }
        when (val link = DeepLink.decode(intent.getStringExtra(DeepLink.EXTRA))) {
            null -> Unit
            is DeepLink.Url -> openUrl(link.url)
            else -> commands.trySend(AppCommand.Open(link))
        }
        intent.removeExtra(DeepLink.EXTRA)
    }

    // Hardware keyboard support for Googlebook / ChromeOS, tablets with keyboards and DeX-style desktops.
    // Android offers Ctrl shortcuts here once no view (a text field, say) has used the key.
    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && event.isCtrlPressed && !event.isAltPressed) {
            val command = when (keyCode) {
                KeyEvent.KEYCODE_1 -> AppCommand.Go(TopLevel.Collection)
                KeyEvent.KEYCODE_2 -> AppCommand.Go(TopLevel.Wanted)
                KeyEvent.KEYCODE_3 -> AppCommand.Go(TopLevel.Discover)
                KeyEvent.KEYCODE_4 -> AppCommand.Go(TopLevel.Prices)
                KeyEvent.KEYCODE_5 -> AppCommand.Go(TopLevel.News)
                KeyEvent.KEYCODE_6 -> AppCommand.Go(TopLevel.Profile)
                KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_K -> AppCommand.Search
                KeyEvent.KEYCODE_N -> AppCommand.AddWatch
                KeyEvent.KEYCODE_L -> AppCommand.Import("")
                KeyEvent.KEYCODE_COMMA -> AppCommand.Settings
                else -> null
            }
            if (command != null) {
                commands.trySend(command)
                return true
            }
        }
        return super.onKeyShortcut(keyCode, event)
    }

    /** Lists the shortcuts in the system keyboard-shortcut helper (Search + / on ChromeOS, Meta + / on Android). */
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        fun ctrl(label: String, key: Int) = KeyboardShortcutInfo(label, key, KeyEvent.META_CTRL_ON)
        data += KeyboardShortcutGroup(
            getString(R.string.app_name),
            listOf(
                ctrl("Collection", KeyEvent.KEYCODE_1),
                ctrl("Wanted", KeyEvent.KEYCODE_2),
                ctrl("Search", KeyEvent.KEYCODE_3),
                ctrl("Prices", KeyEvent.KEYCODE_4),
                ctrl("News", KeyEvent.KEYCODE_5),
                ctrl("Search watches", KeyEvent.KEYCODE_F),
                ctrl("Add a watch", KeyEvent.KEYCODE_N),
                ctrl("Import from a link", KeyEvent.KEYCODE_L),
                ctrl("Settings", KeyEvent.KEYCODE_COMMA),
            ),
        )
    }
}
