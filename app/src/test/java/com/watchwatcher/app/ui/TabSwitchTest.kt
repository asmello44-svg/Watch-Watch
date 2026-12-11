package com.watchwatcher.app.ui

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import org.junit.Assert.assertTrue

/**
 * Switching back to a tab only moves it into view: none of its screen is built again. (Building the
 * whole screen in the switch's first frame made every switch stall and then jump.)
 */
@OptIn(InternalComposeTracingApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(sdk = [37])
class TabSwitchTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WatchWatcherApp>()

    // What composes during the frames of a switch.
    private val calls = mutableListOf<String>()
    private val tracer = object : CompositionTracer {
        override fun isTraceInProgress() = true
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { calls += info }
        override fun traceEventEnd() {}
    }
    private val off = object : CompositionTracer {
        override fun isTraceInProgress() = false
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {}
        override fun traceEventEnd() {}
    }

    @Before
    fun setUp(): Unit = runBlocking {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(app).build())
        val c = app.container
        c.catalog.ensureSeeded()
        c.settings.setOnboardingDone()
        c.settings.dismissShopsHint()
        for ((id, s) in listOf(
            "omega-speedmaster-moonwatch-professional-310-30-42-50-01-001" to OwnershipStatus.OWNED,
            "rolex-submariner-date-126610ln" to OwnershipStatus.WISHLIST,
            "rolex-gmt-master-ii-126710blro" to OwnershipStatus.OWNED,
        )) {
            val w = c.catalog.get(id) ?: continue
            c.database.collectionDao().insert(CollectionItemEntity(catalogId = w.id, brand = w.brand, model = w.model, reference = w.reference, status = s))
        }
    }

    @After
    fun tearDown() {
        Composer.setTracer(off)
        SingletonImageLoader.reset()
    }

    @Test
    fun `switching back to a tab moves it without building it again`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            // Every tab opened, twice, so each has finished loading (News waits for its feeds) before
            // the switches measured below.
            repeat(2) {
                for ((tab, shows) in listOf("Wanted" to "Submariner Date", "Search" to "Browse by brand", "Prices" to "Prices", "News" to "News", "Profile" to "Profile", "Collection" to "My collection")) {
                    compose.tap(tab)
                    compose.waitForText(shows)
                    Thread.sleep(300)
                    compose.waitForIdle()
                }
            }

            for (tab in listOf("Wanted", "Search", "Prices", "News", "Profile", "Collection")) {
                val frames = switchTo(tab)
                val screens = frames.flatten().filter { it.startsWith("com.watchwatcher.app.ui.") }
                    .map { it.substringBefore(" (").substringAfterLast('.') }
                    .filter { it.endsWith("Screen") }
                assertTrue("$tab was built again: $screens", screens.isEmpty())
                val busiest = frames.maxOf { it.size }
                assertTrue("a frame of the switch to $tab composed $busiest things", busiest < 400)
            }
        }
    }

    @Test
    fun `going back to a list shows it without building it again`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText("My collection")
            repeat(2) {
                // Open a watch, let its page finish, and go back: the second round is the one measured.
                compose.waitForText("Speedmaster")
                compose.onAllNodes(hasText("Speedmaster", substring = true)).onFirst().performClick()
                compose.waitForText("Overview")
                Thread.sleep(300)
                compose.waitForIdle()
                val frames = play { scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() } }
                compose.waitForText("My collection")
                if (it == 1) {
                    val screens = frames.flatten().filter { c -> c.startsWith("com.watchwatcher.app.ui.") }
                        .map { c -> c.substringBefore(" (").substringAfterLast('.') }
                        .filter { c -> c.endsWith("Screen") }
                    assertTrue("going back built screens again: $screens", screens.isEmpty())
                    val busiest = frames.maxOf { f -> f.size }
                    assertTrue("a frame of going back composed $busiest things", busiest < 400)
                }
            }
        }
    }

    /** Taps [tab] and plays the switch frame by frame; returns what composed in each frame. */
    private fun switchTo(tab: String): List<List<String>> = play { compose.tap(tab) }

    /** Does [action] and plays what follows frame by frame; returns what composed in each frame. */
    private fun play(action: () -> Unit): List<List<String>> {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        Composer.setTracer(tracer)
        calls.clear()
        action()
        val frames = (1..30).map {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            calls.toList().also { calls.clear() }
        }
        Composer.setTracer(off)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        return frames
    }

    private fun ComposeTestRule.waitForText(text: String) {
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun ComposeTestRule.tap(text: String) = onAllNodes(hasText(text)).onFirst().performClick()
}
