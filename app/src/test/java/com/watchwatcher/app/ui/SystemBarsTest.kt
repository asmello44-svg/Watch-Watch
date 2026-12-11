package com.watchwatcher.app.ui

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.watchwatcher.app.MainActivity
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.settings.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The status bar's icons stay readable when the app's Light/Dark choice differs from the phone's. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class SystemBarsTest {

    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<WatchWatcherApp>()

    @Before
    fun setUp(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        app.container.catalog.ensureSeeded()
        app.container.settings.setOnboardingDone()
    }

    private fun lightIcons(mode: ThemeMode, phoneNight: Boolean): Boolean {
        RuntimeEnvironment.setQualifiers(if (phoneNight) "night" else "notnight")
        runBlocking { app.container.settings.setThemeMode(mode) }
        var light = false
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitUntil(15_000) { compose.onAllNodesWithText("My collection").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            // "Light" status bar appearance means dark icons, for a light page.
            scenario.onActivity { light = WindowCompat.getInsetsController(it.window, it.window.decorView).isAppearanceLightStatusBars }
        }
        return light
    }

    @Test
    fun `app set to dark on a light phone gets light icons`() = assertEquals(false, lightIcons(ThemeMode.DARK, phoneNight = false))

    @Test
    fun `app set to light on a dark phone gets dark icons`() = assertEquals(true, lightIcons(ThemeMode.LIGHT, phoneNight = true))

    @Test
    fun `following the phone`() {
        assertEquals(true, lightIcons(ThemeMode.SYSTEM, phoneNight = false))
    }
}
