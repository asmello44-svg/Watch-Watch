package com.watchwatcher.app.ui

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.activity.BackEventCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.testing.WorkManagerTestInitHelper
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.watchwatcher.app.MainActivity
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.preowned.PreOwnedStock
import com.watchwatcher.app.data.preowned.PreOwnedWatch
import com.watchwatcher.app.notifications.DeepLink
import com.watchwatcher.app.ui.common.PhotoZoom
import com.watchwatcher.app.ui.common.SwipeDecision
import com.watchwatcher.app.ui.navigation.ScreenMotion
import androidx.compose.ui.geometry.Offset
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Swiping between tabs, Back staying in the open tab, and the long-press menus on watch cards. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(sdk = [37])
class GestureNavigationTest {

    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<WatchWatcherApp>()
    private var owned = 0L
    private var wanted = 0L

    @Before
    fun setUp(): Unit = runBlocking {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(app).build())
        val c = app.container
        c.catalog.ensureSeeded()
        c.settings.setOnboardingDone()
        c.settings.dismissShopsHint()
        suspend fun add(id: String, status: OwnershipStatus): Long {
            val w = c.catalog.get(id)!!
            return c.database.collectionDao().insert(
                CollectionItemEntity(catalogId = w.id, brand = w.brand, model = w.model, reference = w.reference, status = status),
            )
        }
        owned = add("omega-speedmaster-moonwatch-professional-310-30-42-50-01-001", OwnershipStatus.OWNED)
        wanted = add("rolex-submariner-date-126610ln", OwnershipStatus.WISHLIST)
    }

    @After
    fun tearDown() = SingletonImageLoader.reset()

    @Test
    fun `a swipe follows the finger's direction and needs some distance or speed`() {
        val d = 100f
        val f = 1000f
        assertEquals(1, SwipeDecision.direction(-150f, 0f, d, f, rtl = false)) // dragged left far enough: next tab
        assertEquals(-1, SwipeDecision.direction(150f, 0f, d, f, rtl = false))
        assertEquals(0, SwipeDecision.direction(-40f, -200f, d, f, rtl = false)) // short and slow: stay
        assertEquals(1, SwipeDecision.direction(-40f, -1500f, d, f, rtl = false)) // short but quick flick
        assertEquals(-1, SwipeDecision.direction(-150f, 0f, d, f, rtl = true)) // mirrored right-to-left
        assertEquals(0, SwipeDecision.direction(-150f, 1500f, d, f, rtl = false)) // dragged, then flicked back: stay
    }

    @Test
    fun `pinching zooms around the fingers and the photo can't be dragged off screen`() {
        val w = 1000f
        val h = 2000f
        // Zoom 2x with the fingers at the top-left quarter: that spot of the photo stays under them.
        val focus = Offset(250f, 500f)
        val z = PhotoZoom.zoomAround(PhotoZoom(), 2f, focus, Offset.Zero, w, h)
        assertEquals(2f, z.scale)
        val centre = Offset(w / 2, h / 2)
        val photoPointUnderFingers = centre + (focus - centre - z.offset) / z.scale
        assertEquals(focus.x, photoPointUnderFingers.x, 0.01f)
        assertEquals(focus.y, photoPointUnderFingers.y, 0.01f)
        // Panning far is stopped at the photo's edge, and zooming back out recentres it.
        val panned = PhotoZoom.zoomAround(z, 1f, focus, Offset(5_000f, 5_000f), w, h)
        assertEquals(w / 2, panned.offset.x, 0.01f)
        assertEquals(h / 2, panned.offset.y, 0.01f)
        assertEquals(PhotoZoom(), PhotoZoom.zoomAround(panned, 0.1f, focus, Offset.Zero, w, h))
    }

    @Test
    fun `swiping sideways moves between tabs`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            compose.onRoot().performTouchInput { swipeLeft() }
            compose.waitForText("Wanted")
            compose.waitForText("Submariner Date")
            compose.waitUntilGone("My collection")
            compose.onRoot().performTouchInput { swipeRight() }
            compose.waitForText("My collection")
            // There's no tab before Collection: a swipe that way stays put.
            compose.onRoot().performTouchInput { swipeRight() }
            compose.waitForIdle()
            compose.waitForText("My collection")
        }
    }

    @Test
    fun `a drag moves both tabs with the finger, a short one goes back and a long one goes on`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            fun x(text: String) = compose.onAllNodesWithText(text).onFirst().fetchSemanticsNode().positionInRoot.x
            compose.waitForText("My collection")
            compose.clickText("Wanted", exact = true)
            compose.waitForText("Submariner Date")
            compose.waitUntilGone("My collection")
            val wantedAtRest = x("Submariner Date")
            compose.clickText("Collection", exact = true)
            compose.waitForText("My collection")
            compose.waitUntilGone("Submariner Date")
            val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
            val collectionAtRest = x("My collection")

            // A slow drag a fifth of the way across, finger still down.
            compose.onRoot().performTouchInput {
                down(center)
                repeat(30) { moveBy(Offset(-width * 0.2f / 30, 0f), delayMillis = 40) }
            }
            compose.waitForIdle()
            val moved = x("My collection") - collectionAtRest
            assertTrue("Collection follows the finger: $moved of $width", moved < -width * 0.12f && moved > -width * 0.22f)
            // Wanted sits exactly one page to the right and moves with it: no gap, no lag.
            val wantedShift = x("Submariner Date") - wantedAtRest
            assertEquals("Wanted is a page behind Collection", width + moved, wantedShift, 2f)

            // Let go: not far or fast enough, so both pages go back and nothing switches.
            compose.onRoot().performTouchInput { up() }
            compose.waitForIdle()
            compose.waitUntilGone("Submariner Date")
            assertEquals(collectionAtRest, x("My collection"), 1f)
            assertTrue(compose.onAllNodes(hasText("Collection") and isSelected()).fetchSemanticsNodes().isNotEmpty())

            // A slow drag past a third of the screen carries on to Wanted.
            compose.onRoot().performTouchInput {
                down(center)
                repeat(30) { moveBy(Offset(-width * 0.45f / 30, 0f), delayMillis = 40) }
                up()
            }
            compose.waitForText("Submariner Date")
            compose.waitUntilGone("My collection")
            assertEquals(wantedAtRest, x("Submariner Date"), 1f)
            assertTrue(compose.onAllNodes(hasText("Wanted") and isSelected()).fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test
    fun `dragging past the first tab gives a little and springs back`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            fun x(text: String) = compose.onAllNodesWithText(text).onFirst().fetchSemanticsNode().positionInRoot.x
            compose.waitForText("My collection")
            val atRest = x("My collection")
            val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
            compose.onRoot().performTouchInput {
                down(center)
                repeat(30) { moveBy(Offset(width * 0.5f / 30, 0f), delayMillis = 40) }
            }
            compose.waitForIdle()
            val give = x("My collection") - atRest
            val limit = 24 * app.resources.displayMetrics.density
            assertTrue("a small give at the edge: $give", give > 0f && give <= limit + 1f)
            compose.onRoot().performTouchInput { up() }
            compose.waitForIdle()
            assertEquals(atRest, x("My collection"), 1f)
        }
    }

    @Test
    fun `switching tabs moves the two screens side by side, fully drawn`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            compose.clickText("Wanted", exact = true)
            compose.waitForText("Submariner Date")
            compose.clickText("Collection", exact = true)
            compose.waitForText("My collection")

            compose.mainClock.autoAdvance = false
            compose.onAllNodes(hasText("Wanted")).onFirst().performClick()
            compose.stepFrames(ScreenMotion.TAB_MS / 2L)
            val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
            // Where each title is drawn, including off screen.
            val leaving = compose.onAllNodesWithText("My collection").onFirst().fetchSemanticsNode().positionInRoot.x
            val arriving = compose.onAllNodesWithText("Submariner Date").onFirst().fetchSemanticsNode().positionInRoot.x
            // Halfway through, Collection is well on its way out to the left with Wanted right behind it:
            // the pages travel a whole width, edge to edge. (A short slide with a fade-through left both
            // pages nearly transparent at this point, so the screen blinked.)
            assertTrue("Collection has moved most of the way out: $leaving of $width", leaving < -width / 4)
            assertTrue("Wanted follows a page width behind", arriving - leaving > width * 0.9f)
            compose.mainClock.autoAdvance = true
            compose.waitUntilGone("My collection")
        }
    }

    @Test
    fun `a tab that reopens on a watch page slides like a tab`() {
        RuntimeEnvironment.setQualifiers("w1280dp-h800dp-land-mdpi")
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("Speedmaster")
            // Open the watch from Collection; the rail stays, so Wanted is one click away.
            compose.onAllNodes(hasText("310.30.42.50.01.001", substring = true)).onFirst().performClick()
            compose.waitForText("Overview")
            compose.clickText("Wanted", exact = true)
            compose.waitForText("Submariner Date")
            compose.waitUntilGone("Overview")

            // Back to Collection: it reopens on the watch page, coming in from the left as a whole page,
            // not as a screen opened on top of Wanted.
            compose.mainClock.autoAdvance = false
            compose.onAllNodes(hasText("Collection")).onFirst().performClick()
            compose.stepFrames(ScreenMotion.TAB_MS / 2L)
            val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
            val arriving = compose.onAllNodesWithText("Overview").onFirst().fetchSemanticsNode().positionInRoot.x
            val leaving = compose.onAllNodesWithText("Submariner Date").onFirst().fetchSemanticsNode().positionInRoot.x
            assertTrue("the watch page comes from the left", arriving < leaving)
            assertTrue("a page apart: ${leaving - arriving} of $width", leaving - arriving > width * 0.5f)
            compose.mainClock.autoAdvance = true
            compose.waitUntilGone("Submariner Date")
            compose.waitForText("Overview")
        }
    }

    @Test
    fun `a sheet opened on a tab doesn't stay up over another tab, and comes back with its tab`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun ctrl(key: Int) {
                scenario.onActivity { it.dispatchKeyShortcutEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, 0, KeyEvent.META_CTRL_ON)) }
                compose.waitForIdle()
            }
            compose.waitForText("My collection")
            compose.clickText("Profile", exact = true)
            compose.waitForText("Prices followed")
            compose.onAllNodes(hasText("Change")).onFirst().performScrollTo().performClick()
            compose.waitForText("Only shops on your list appear here")
            // A switch from outside the screen, as a notification or a keyboard shortcut does.
            ctrl(KeyEvent.KEYCODE_5)
            compose.waitForText("News")
            compose.waitUntilGone("Only shops on your list appear here")
            ctrl(KeyEvent.KEYCODE_6)
            compose.waitForText("Only shops on your list appear here")
        }
    }

    @Test
    fun `swiping the featured carousel scrolls it and stays on Search`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            compose.clickText("Search", exact = true)
            compose.waitForText("Featured references")
            val header = compose.onAllNodesWithText("Featured references").onFirst().fetchSemanticsNode().boundsInRoot
            // Just below the header, over the carousel's cards.
            val y = header.bottom + 120 * app.resources.displayMetrics.density
            compose.onRoot().performTouchInput { swipe(Offset(width * 0.85f, y), Offset(width * 0.15f, y), durationMillis = 250) }
            compose.waitForIdle()
            compose.waitForText("Featured references")
            assertTrue(compose.onAllNodesWithText("Price tracker").fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun `a back swipe slides the watch page with the finger and finishes the slide when let go`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun node(text: String) = compose.onAllNodesWithText(text).onFirst().fetchSemanticsNode()
            compose.waitForText("My collection")
            compose.clickText("Wanted", exact = true)
            compose.waitForText("Submariner Date")
            val listAtRest = node("Submariner Date").positionInRoot.x
            compose.clickText("Submariner Date")
            compose.waitForText("Specs")
            compose.waitForIdle()
            val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
            val pageAtRest = node("Specs").boundsInRoot

            // A swipe in from the left edge, 40% of the way.
            scenario.onActivity {
                it.onBackPressedDispatcher.dispatchOnBackStarted(BackEventCompat(5f, 900f, 0f, BackEventCompat.EDGE_LEFT))
                it.onBackPressedDispatcher.dispatchOnBackProgressed(BackEventCompat(width * 0.4f, 900f, 0.4f, BackEventCompat.EDGE_LEFT))
            }
            compose.waitForIdle()
            val page = node("Specs").boundsInRoot
            // The page has slid right with the finger, at full size (Navigation's default shrank it to 70%).
            assertEquals("the page keeps its size", pageAtRest.width, page.width, 1f)
            assertEquals("the page follows the finger", pageAtRest.left + width * 0.4f, page.left, width * 0.02f)
            // The list is there beneath it. (Its picture drifts into place with the slide; the list itself,
            // which takes touches and accessibility, stays put, so it can't be measured here.)
            assertTrue(compose.onAllNodesWithText("Submariner Date").fetchSemanticsNodes().isNotEmpty())

            // Let go: the slide carries on from there straight away, then the list is back in place.
            compose.mainClock.autoAdvance = false
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.stepFrames(80)
            val moving = compose.onAllNodesWithText("Specs").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.left
            assertTrue("the page keeps sliding after the finger lifts: $moving", moving == null || moving > page.left + width * 0.05f)
            compose.mainClock.autoAdvance = true
            compose.waitUntilGone("Specs")
            compose.waitForIdle()
            assertEquals(listAtRest, node("Submariner Date").positionInRoot.x, 1f)
            assertTrue(compose.onAllNodesWithText("My collection").fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun `back steps through the open tab and never jumps to Collection`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText("My collection")
            compose.clickText("Wanted", exact = true)
            compose.waitForText("Submariner Date")
            compose.clickText("Submariner Date")
            compose.waitForText("Specs")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForText("Submariner Date")
            compose.waitUntilGone("Specs")
            assertTrue(compose.onAllNodesWithText("My collection").fetchSemanticsNodes().isEmpty())
            // On the tab's first screen Back belongs to the system (the app goes to the background)
            // instead of switching to the Collection tab.
            var appHandlesBack = true
            scenario.onActivity { appHandlesBack = it.onBackPressedDispatcher.hasEnabledCallbacks() }
            assertFalse(appHandlesBack)
        }
    }

    @Test
    fun `a quick double tap opens a watch once, and a double back goes back once`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText("My collection")
            compose.clickText("Wanted", exact = true)
            compose.waitForText("Submariner Date")
            compose.mainClock.autoAdvance = false
            compose.onAllNodesWithText("Submariner Date").onFirst().performClick()
            compose.mainClock.advanceTimeBy(48)
            compose.onAllNodesWithText("Submariner Date").onFirst().performClick()
            compose.mainClock.autoAdvance = true
            compose.waitForText("Specs")
            // One Back is enough to close it: only one watch page was opened.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntilGone("Specs")
            compose.waitForText("Submariner Date")

            // Two quick taps on the top bar's back arrow close the watch, and stay on the Wanted list
            // instead of closing the list too and leaving an empty window.
            compose.clickText("Submariner Date")
            compose.waitForText("Specs")
            compose.mainClock.autoAdvance = false
            compose.onAllNodesWithContentDescription("Back").onFirst().performClick()
            compose.mainClock.advanceTimeBy(48)
            compose.onAllNodesWithContentDescription("Back").onFirst().performClick()
            compose.mainClock.autoAdvance = true
            compose.waitUntilGone("Specs")
            compose.waitForText("Submariner Date")
            assertTrue(compose.onAllNodesWithText("My collection").fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun `search opens the keyboard once, not again after rotating`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText("My collection")
            compose.clickText("Prices", exact = true)
            compose.waitForText("Track a watch")
            compose.clickText("Track a watch")
            compose.waitUntil(15_000) { compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
            scenario.recreate()
            compose.waitForText("Featured references")
            compose.waitForIdle()
            assertTrue(compose.onAllNodes(isFocused()).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun `typing in the compare search box shows every letter right away`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            compose.clickText("Wanted", exact = true)
            compose.waitForText("Submariner Date")
            compose.clickText("Submariner Date")
            compose.waitForText("Specs")
            compose.onAllNodes(hasContentDescription("Compare with another watch")).onFirst().performClick()
            compose.waitForText("Your watches")
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("GMT")
            compose.onAllNodes(hasSetTextAction()).onFirst().assert(hasText("GMT"))
        }
    }

    @Test
    fun `a search opened from Prices slides in over it, not like a tab switch`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            compose.clickText("Prices", exact = true)
            compose.waitForText("Track a watch")
            compose.mainClock.autoAdvance = false
            compose.onAllNodesWithText("Track a watch").onFirst().performClick()
            compose.mainClock.advanceTimeBy(64)
            val width = compose.onRoot().fetchSemanticsNode().size.width
            // The search box is drawn from the first frame (the results below it load later).
            val x = compose.onAllNodes(hasSetTextAction()).onFirst().fetchSemanticsNode().positionInRoot.x
            compose.mainClock.autoAdvance = true
            // Opened screens come in from the end side (the right); Search is left of Prices on the
            // bar, so a tab switch would have brought it in from the left.
            assertTrue("search at x=$x of $width", x > 0f && x < width)
        }
    }

    @Test
    fun `the Search tab takes a watch page opened from search back to search`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            // The Collection tab's "Search the watch database" opens the Search tab with the box focused.
            compose.onAllNodes(hasContentDescription("Add a watch")).onFirst().performClick()
            compose.clickText("Search the watch database")
            compose.waitForText("Featured references")
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("126610LN")
            compose.waitForText("Submariner Date")
            compose.clickText("Submariner Date")
            compose.waitForText("Specs")
            compose.onAllNodes(hasText("Search") and isSelected()).onFirst().performClick()
            compose.waitUntilGone("Specs")
            assertTrue(compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test
    fun `the bottom bar stays on a watch page, and its tab takes you back to the list`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            compose.clickText("Wanted", exact = true)
            compose.waitForText("Submariner Date")
            compose.clickText("Submariner Date")
            compose.waitForText("Specs")
            val wantedTab = hasText("Wanted") and isSelected()
            assertEquals(1, compose.onAllNodes(wantedTab).fetchSemanticsNodes().size)
            compose.onAllNodes(wantedTab).onFirst().performClick()
            compose.waitUntilGone("Specs")
            compose.waitForText("Submariner Date")
            assertTrue(compose.onAllNodesWithText("My collection").fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun `tapping a watch photo opens it full screen, and swiping the page changes its tab`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            compose.clickText("Wanted", exact = true)
            compose.clickText("Submariner Date")
            compose.waitForText("Overview")
            compose.onAllNodes(hasClickLabel("Open photo")).onFirst().performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Close photo")).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(hasContentDescription("Close photo")).onFirst().performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Close photo")).fetchSemanticsNodes().isEmpty() }
            // From Wanted the watch opens on its Prices tab; go to Overview, then swipe left over its
            // content: the Specs tab opens.
            compose.clickText("Overview", exact = true)
            compose.waitForText("At a glance")
            val glance = compose.onAllNodes(hasText("At a glance", substring = true)).onFirst()
            glance.performScrollTo()
            compose.waitForIdle()
            val y = glance.fetchSemanticsNode().boundsInRoot.center.y
            compose.onRoot().performTouchInput { swipe(Offset(width * 0.85f, y), Offset(width * 0.15f, y), durationMillis = 200) }
            compose.waitForText("Water resistance")
        }
    }

    @Test
    fun `long press on a collection watch offers actions`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("Speedmaster")
            // The card in the list (the header above it can name the same watch).
            val card = hasText("310.30.42.50.01.001", substring = true)
            compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(card)
            compose.onAllNodes(card).onFirst().performTouchInput { longClick() }
            compose.waitForText("Edit details")
            compose.waitForText("Compare")
            compose.clickText("Mark as sold", exact = true)
            compose.waitUntil(10_000) { runBlocking { app.container.collection.get(owned)?.status } == OwnershipStatus.SOLD }
        }
    }

    @Test
    fun `long press on a search result adds it to the collection`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("My collection")
            compose.clickText("Search", exact = true)
            compose.waitUntil(15_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("pepsi")
            compose.waitForText("126710BLRO")
            compose.waitForText("1 watch")
            compose.onAllNodes(hasText("GMT-Master II", substring = true)).onFirst().performTouchInput { longClick() }
            compose.waitForText("Add to my collection")
            compose.waitForText("Add to Wanted")
            compose.clickText("Add to my collection", exact = true)
            compose.waitUntil(10_000) {
                runBlocking { app.container.database.collectionDao().getAll() }.any { it.reference.contains("126710BLRO") && it.status == OwnershipStatus.OWNED }
            }
        }
    }

    @Test
    fun `a pre-owned alert opens the Pre-owned section on the wanted watches`() {
        fun used(id: Long, brand: String, name: String, reference: String) = PreOwnedWatch(id, brand, name, 9_000.0, url = "https://www.analogshift.com/products/w$id", reference = reference)
        val saved = File(app.cacheDir, "pre-owned.json")
        saved.writeText(
            Http.json.encodeToString(
                PreOwnedStock.serializer(),
                PreOwnedStock(System.currentTimeMillis(), "USD", listOf(used(1, "Patek Philippe", "Aquanaut", "5167A-001"), used(2, "Rolex", "Submariner 'Date'", "126610LN"))),
            ),
        )
        fun tap() = Intent(app, MainActivity::class.java).putExtra(DeepLink.EXTRA, DeepLink.PreOwned.encode())
        try {
            // From a closed app.
            ActivityScenario.launch<MainActivity>(tap()).use { scenario ->
                compose.waitForText("2 watches in stock")
                compose.waitForText("Submariner 'Date'")
                assertTrue(compose.onAllNodesWithText("Aquanaut").fetchSemanticsNodes().isEmpty())
                // The rest of the stock is one tap away, and stays in view: the alert was answered.
                compose.clickText("On your Wanted list · 1", exact = true)
                compose.waitForText("Aquanaut")
                compose.clickText("Tracking", exact = true)
                compose.waitForText("Price tracker")
                compose.clickText("Profile", exact = true)
                compose.waitForText("Prices followed")
                compose.clickText("Prices", exact = true)
                compose.waitForText("Price tracker")
                // Another alert, with the app open on another tab.
                compose.clickText("Profile", exact = true)
                compose.waitForText("Prices followed")
                scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, tap()) }
                compose.waitForText("2 watches in stock")
                compose.waitForText("Submariner 'Date'")
                compose.waitUntilGone("Aquanaut")
            }
        } finally {
            saved.delete()
        }
    }

    private fun hasClickLabel(label: String) =
        SemanticsMatcher("click label is $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

    private fun ComposeTestRule.waitForText(text: String) {
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    /**
     * Plays [ms] of frames one by one, as a phone does: one big jump of the clock is a single frame.
     * Between frames the main thread runs its queued work (as it does on a phone), and the switch
     * gets two extra frames, because an animation starts moving on the frame after it starts.
     */
    private fun ComposeTestRule.stepFrames(ms: Long) {
        repeat((ms / 16 + 2).toInt()) {
            mainClock.advanceTimeByFrame()
            waitForIdle()
        }
    }

    private fun ComposeTestRule.waitUntilGone(text: String) {
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    }

    private fun ComposeTestRule.clickText(text: String, exact: Boolean = false) {
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText(text, substring = !exact)).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasText(text, substring = !exact)).onFirst().performClick()
        waitForIdle()
    }
}
