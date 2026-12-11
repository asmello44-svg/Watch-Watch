package com.watchwatcher.app.perf

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.request.crossfade
import com.watchwatcher.app.MainActivity
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.NewsCategory
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceOfferEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Measures the main thread's work in every frame of the interactions people use most: tab switches
 * (tapped, swiped, and after a tab was out of view a while), opening a watch and going back, and
 * scrolling. Run with WATCHWATCHER_PERF=1; writes app/build/frame-costs.txt.
 *
 * Times are the JVM's, much faster than a phone's, so they're for comparing, not absolute: what
 * matters is which frames stand out and how much composes in them.
 */
@OptIn(InternalComposeTracingApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY) // no software painting: only the app's own main-thread work counts
@Config(sdk = [37])
class FrameCostProbe {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WatchWatcherApp>()
    private val out = StringBuilder()
    private val windows = StringBuilder()

    private var calls = 0
    private val names = mutableListOf<String>()
    private val tracer = object : CompositionTracer {
        override fun isTraceInProgress() = true
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { calls++; names += info.substringBefore(" (") }
        override fun traceEventEnd() {}
    }

    private val off = object : CompositionTracer {
        override fun isTraceInProgress() = false
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {}
        override fun traceEventEnd() {}
    }

    @Before
    fun setUp(): Unit = runBlocking {
        assumeTrue(System.getenv("WATCHWATCHER_PERF") == "1")
        // No network: every request fails at once, the same way every run.
        for (p in listOf("http", "https")) { System.setProperty("$p.proxyHost", "127.0.0.1"); System.setProperty("$p.proxyPort", "9") }
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        // Every picture "downloads" as a real 600 px bitmap, as on a phone.
        val picture = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(app).components {
                add(object : Interceptor {
                    override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
                        SuccessResult(picture.copy(Bitmap.Config.ARGB_8888, false).asImage(), chain.request, DataSource.NETWORK)
                })
            }.crossfade(true).build(),
        )
        val c = app.container
        c.catalog.ensureSeeded()
        c.settings.setOnboardingDone()
        c.settings.dismissShopsHint()
        val catalog = c.database.catalogDao()
        val dao = c.database.collectionDao()
        val now = System.currentTimeMillis()
        val owned = listOf(
            "omega-speedmaster-moonwatch-professional-310-30-42-50-01-001", "grand-seiko-snowflake-sbga211",
            "seiko-prospex-alpinist-spb121", "casio-g-shock-dw-5600e-dw-5600e-1v", "rolex-gmt-master-ii-126710blro",
            "Cartier", "Longines", "tudor-black-bay-fifty-eight-m79030n-0001", // newest first: Black Bay on top
        )
        val wanted = listOf("rolex-submariner-date-126610ln", "a-lange-sohne-lange-1-191-032", "tag-heuer-carrera-chronograph-39-mm-glassbox-cbs2210-fc6534")
        val rows = catalog.all()
        for ((ids, status) in listOf(owned to OwnershipStatus.OWNED, wanted to OwnershipStatus.WISHLIST)) {
            for (id in ids) {
                val w = catalog.get(id) ?: rows.firstOrNull { it.brand == id && it.imageUrl != null } ?: continue
                val itemId = dao.insert(CollectionItemEntity(catalogId = w.id, brand = w.brand, model = w.model, reference = w.reference, status = status, purchasePrice = 5_000.0, estimatedValue = 5_500.0, purchaseDate = now - 400L * 86_400_000, addedAt = now + ids.indexOf(id) * 1000L))
                if (status == OwnershipStatus.WISHLIST) {
                    val t = c.prices.createTracker(w.brand, w.model, w.reference, catalogId = w.id, collectionItemId = itemId, targetPrice = 5_000.0)
                    c.database.priceDao().replaceOffers(t, (1..6).map { i ->
                        PriceOfferEntity(trackerId = t, sourceId = "shops", sourceName = "Shop websites", seller = "Shop $i", title = "${w.brand} ${w.model}", price = 5_000.0 + i * 100, currency = "USD", url = "https://example.com/$i", reputable = true)
                    })
                }
            }
        }
        c.database.newsDao().insertAll((0 until 60).map { i ->
            NewsArticleEntity(id = "seed-$i", title = "Story number $i about a new watch launch with a long headline", url = "https://example.com/n$i", sourceName = "Monochrome", feedId = "seed", summary = "A closer look at what's new.", imageUrl = "https://example.com/n$i.jpg", publishedAt = now - i * 3_600_000L, category = NewsCategory.LAUNCH)
        })
    }

    @Test
    fun `frame costs`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            settle()
            // Every tab once, so each is built and has loaded.
            for ((tab, shows) in listOf("Wanted" to "Wanted", "Search" to "Browse by brand", "Prices" to "Prices", "News" to "News", "Profile" to "Profile", "Collection" to "My collection")) {
                compose.tap(tab); compose.waitForText(shows); settle()
            }
            // JIT warm-up of the paths measured below.
            repeat(3) { openAndBack("Black Bay"); compose.tap("Wanted"); settle(); compose.tap("Collection"); settle() }

            measure("open a watch (Collection)") { compose.tap("Black Bay") }
            measure("back to Collection") { Espresso.pressBack() }
            measure("switch Collection -> Wanted") { compose.tap("Wanted") }
            measure("switch Wanted -> Search") { compose.tap("Search") }
            measure("switch Search -> News") { compose.tap("News") }
            measure("switch News -> Collection") { compose.tap("Collection") }
            idle(6)
            measure("switch to Wanted after 6 s away") { compose.tap("Wanted") }
            idle(6)
            measure("swipe Wanted -> Search (after 6 s)") { compose.onRoot().performTouchInput { swipeLeft(startX = right - 40f, endX = left + 40f) } }
            measure("swipe Search -> Prices") { compose.onRoot().performTouchInput { swipeLeft(startX = right - 40f, endX = left + 40f) } }
            measure("switch Prices -> Collection") { compose.tap("Collection") }
            measure("scroll Collection") { compose.onRoot().performTouchInput { swipeUp(startY = bottom - 300f, endY = top + 300f) } }
            measure("switch -> News") { compose.tap("News") }
            measure("scroll News") { compose.onRoot().performTouchInput { swipeUp(startY = bottom - 300f, endY = top + 300f) } }
            measure("switch -> Wanted") { compose.tap("Wanted") }
            measure("open a watch (Wanted)") { compose.tapAny("Submariner", "Carrera", "Lange") }
            measure("back to Wanted") { Espresso.pressBack() }
        }
        File("build/frame-costs.txt").writeText(out.toString())
        File("build/frame-windows.tsv").writeText(windows.toString())
        println(out)
    }

    private fun openAndBack(text: String) {
        compose.tap(text); settle(); Espresso.pressBack(); settle()
    }

    private fun settle() {
        repeat(3) { compose.waitForIdle(); Thread.sleep(150); ShadowLooper.idleMainLooper() }
        compose.waitForIdle()
    }

    private fun idle(seconds: Long) {
        ShadowLooper.idleMainLooper(seconds, TimeUnit.SECONDS)
        settle()
    }

    /** Runs [action] and then 40 frames one by one, timing each frame's main-thread work. */
    private fun measure(name: String, action: () -> Unit) {
        settle()
        compose.mainClock.autoAdvance = false
        Composer.setTracer(tracer)
        calls = 0
        names.clear()
        val wallStart = System.currentTimeMillis()
        val t0 = System.nanoTime()
        action()
        val actionMs = (System.nanoTime() - t0) / 1e6
        val actionCalls = calls
        val frames = (1..40).map {
            calls = 0
            val s = System.nanoTime()
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            ShadowLooper.idleMainLooper()
            (System.nanoTime() - s) / 1e6 to calls
        }
        Composer.setTracer(off)
        windows.appendLine("$wallStart\t${System.currentTimeMillis()}\t$name")
        compose.mainClock.autoAdvance = true
        settle()
        val top = names.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(25)
        out.appendLine("   composed: " + top.joinToString { "${it.key.substringAfterLast('.')}=${it.value}" })
        val ours = names.filter { it.startsWith("com.watchwatcher") }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(30)
        out.appendLine("   app: " + ours.joinToString { "${it.key.removePrefix("com.watchwatcher.app.ui.")}=${it.value}" })
        names.clear()
        val worst = frames.withIndex().sortedByDescending { it.value.first }.take(3)
        out.appendLine(
            "%-38s input %6.1f ms/%5d calls | total %6.1f ms | worst: %s | calls/frame: %s".format(
                name, actionMs, actionCalls, frames.sumOf { it.first },
                worst.joinToString { "f${it.index + 1} %.1f ms".format(it.value.first) },
                frames.take(14).joinToString(" ") { it.second.toString() },
            ),
        )
    }

    private fun ComposeTestRule.waitForText(text: String) {
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun ComposeTestRule.tapAny(vararg texts: String) =
        tap(texts.first { onAllNodes(hasText(it, substring = true)).fetchSemanticsNodes().isNotEmpty() })

    private fun ComposeTestRule.tap(text: String) = onAllNodes(hasText(text, substring = true)).onFirst().performClick()
}
