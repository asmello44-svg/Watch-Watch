package com.watchwatcher.app.ui

import android.os.Build
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.watchwatcher.app.MainActivity
import com.watchwatcher.app.WatchWatcherApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Starts the app on the Android 17 (API 37) runtime and walks every top-level tab.
 * It checks navigation, not pixels (AppScreenshotTest does those), so it uses the simulated
 * graphics: the native renderer can abort the test process while live content loads.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(sdk = [37])
class Android17SmokeTest {

    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<WatchWatcherApp>()

    @Before
    fun setUp(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        // Pictures show their placeholder, so the result doesn't depend on what's online today.
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(app).build())
        app.container.catalog.ensureSeeded()
        app.container.settings.setOnboardingDone()
    }

    @After
    fun tearDown() = SingletonImageLoader.reset()

    @Test
    fun `app runs on android 17`() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        assertEquals(37, Build.VERSION.SDK_INT)
        ActivityScenario.launch(MainActivity::class.java).use {
            listOf(
                "Collection" to "My collection",
                "Wanted" to "Watches you'd like to own",
                "Search" to "Find any model by brand",
                "Prices" to "Price tracker",
                "News" to "Watch news",
                "Profile" to "Prices followed",
            ).forEach { (tab, text) ->
                compose.waitUntil(15_000) { compose.onAllNodes(hasText(tab)).fetchSemanticsNodes().isNotEmpty() }
                compose.onAllNodes(hasText(tab)).onFirst().performClick()
                compose.waitUntil(15_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            }
        }
    }
}
