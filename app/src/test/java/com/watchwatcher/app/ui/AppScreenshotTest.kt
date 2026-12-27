package com.watchwatcher.app.ui

import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.longClick
import com.watchwatcher.app.data.preowned.PreOwnedWatch
import com.watchwatcher.app.data.preowned.PreOwnedStock
import androidx.compose.ui.test.hasClickAction
import java.io.File
import com.watchwatcher.app.data.share.ScanResult
import com.watchwatcher.app.data.share.CodeScanner
import com.watchwatcher.app.data.share.ListedWatch
import com.watchwatcher.app.data.share.FriendList
import com.watchwatcher.app.data.share.FriendCode
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.video.VideoShelf
import com.watchwatcher.app.data.video.CreatorVideo
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.github.takahirom.roborazzi.captureRoboImage
import com.watchwatcher.app.MainActivity
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.collection.CollectionRepository
import com.watchwatcher.app.data.db.AccuracyReadingEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.NewsCategory
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PricePointEntity
import com.watchwatcher.app.data.db.WearEntity
import com.watchwatcher.app.data.settings.AppPalette
import com.watchwatcher.app.data.settings.ColorStyle
import com.watchwatcher.app.data.settings.ThemeMode
import com.watchwatcher.app.ui.navigation.NAV_ITEM_TAG
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import androidx.test.espresso.Espresso
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/**
 * Drives the real app (MainActivity, navigation, Room, DataStore) on the JVM and records screenshots
 * for a phone and a Googlebook-sized window. Run with: ./gradlew recordRoborazziDebug
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class AppScreenshotTest {

    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<WatchWatcherApp>()

    @Before
    fun seed(): Unit = runBlocking {
        NativeGraphicsWarmUp.ensure()
        SharedFiles.forgetFolders()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val c = app.container
        c.catalog.ensureSeeded()
        c.settings.setOnboardingDone()
        c.settings.dismissShopsHint()
        // Settings outlive a test in the same JVM, so start every test on the default theme: the dark
        // mode test would otherwise leave every later screenshot dark.
        c.settings.setThemeMode(ThemeMode.SYSTEM)
        c.settings.setPalette(AppPalette.HOROLOGY)
        c.settings.setColorStyle(ColorStyle.EXPRESSIVE)

        val dao = c.database.collectionDao()
        val catalog = c.database.catalogDao()
        val today = CollectionRepository.today()
        val day = TimeUnit.DAYS.toMillis(1)
        val now = System.currentTimeMillis()
        suspend fun own(catalogId: String, paid: Double, value: Double?, status: OwnershipStatus = OwnershipStatus.OWNED, bought: Long = 400): Long {
            val w = catalog.get(catalogId)!!
            return dao.insert(
                CollectionItemEntity(
                    catalogId = w.id, brand = w.brand, model = w.model, reference = w.reference, status = status,
                    purchasePrice = paid.takeIf { status == OwnershipStatus.OWNED }, estimatedValue = value,
                    purchaseDate = now - bought * day, hasBox = true, hasPapers = true,
                ),
            )
        }
        val speedy = own("omega-speedmaster-moonwatch-professional-310-30-42-50-01-001", 6_600.0, 6_900.0, bought = 2_000)
        val bb58 = own("tudor-black-bay-fifty-eight-m79030n-0001", 3_975.0, 3_600.0)
        val gs = own("grand-seiko-snowflake-sbga211", 5_800.0, 5_200.0, bought = 900)
        own("seiko-prospex-alpinist-spb121", 750.0, null, bought = 120)
        own("casio-g-shock-dw-5600e-dw-5600e-1v", 55.0, null, bought = 3_000)
        val sub = own("rolex-submariner-date-126610ln", 0.0, null, status = OwnershipStatus.WISHLIST)
        own("a-lange-sohne-lange-1-191-032", 0.0, null, status = OwnershipStatus.WISHLIST)
        listOf(speedy to 0, speedy to 2, speedy to 5, bb58 to 1, bb58 to 4, gs to 3, speedy to 8).forEach { (id, ago) ->
            dao.insertWear(WearEntity(itemId = id, day = today - ago))
        }

        val prices = c.database.priceDao()
        val trackerId = c.prices.createTracker("Rolex", "Submariner Date", "126610LN", catalogId = "rolex-submariner-date-126610ln", collectionItemId = sub, targetPrice = 13_500.0)
        prices.getTracker(trackerId)?.let {
            prices.upsertTracker(it.copy(lastBestPrice = 13_850.0, lastBestSource = "The 1916 Company", lastMedianPrice = 14_600.0, lowestEverPrice = 13_850.0, lastCheckedAt = now - 40 * 60_000))
        }
        prices.replaceOffers(
            trackerId,
            listOf(
                PriceOfferEntity(trackerId = trackerId, sourceId = "serpapi", sourceName = "Google Shopping", seller = "The 1916 Company", title = "Rolex Submariner Date 126610LN 2024 full set", price = 13_850.0, originalPrice = 14_950.0, condition = "Pre-owned", currency = "USD", url = "https://www.watchbox.com/", reputable = true, reputationNote = "The 1916 Company · Pre-owned dealer"),
                PriceOfferEntity(trackerId = trackerId, sourceId = "serpapi", sourceName = "Google Shopping", seller = "Bob's Watches", title = "Rolex Submariner 126610LN Black Dial", price = 14_295.0, originalPrice = 15_100.0, currency = "USD", url = "https://www.bobswatches.com/", reputable = true, condition = "Pre-owned", reputationNote = "Bob's Watches · Pre-owned dealer"),
                PriceOfferEntity(trackerId = trackerId, sourceId = "shops", sourceName = "Shop websites", seller = "Henne Jewelers", title = "Rolex Submariner Date 41mm Oystersteel 126610LN", price = 14_900.0, currency = "USD", url = "https://www.hennejewelers.com/", reputable = true, reputationNote = "Authorized Rolex dealer"),
            ),
        )
        val history = listOf(15_400.0, 15_250.0, 15_300.0, 14_980.0, 14_900.0, 14_700.0, 14_750.0, 14_400.0, 14_200.0, 13_850.0)
        history.forEachIndexed { i, p ->
            prices.insertPricePoint(PricePointEntity(trackerId = trackerId, timestamp = now - (history.size - i) * 6 * day, bestPrice = p, medianPrice = p + 650, offerCount = 12))
        }
        val bbTracker = c.prices.createTracker("Tudor", "Black Bay Fifty-Eight", "M79030N-0001", catalogId = "tudor-black-bay-fifty-eight-m79030n-0001", collectionItemId = bb58)
        prices.getTracker(bbTracker)?.let { prices.upsertTracker(it.copy(lastBestPrice = 3_450.0, lastBestSource = "Jomashop", lastMedianPrice = 3_620.0, lowestEverPrice = 3_450.0, lastCheckedAt = now - 40 * 60_000)) }

        val glassbox = own("tag-heuer-carrera-chronograph-39-mm-glassbox-cbs2210-fc6534", 0.0, null, status = OwnershipStatus.WISHLIST)
        val gbTracker = c.prices.createTracker(
            "TAG Heuer", "Carrera Chronograph 39 mm \"Glassbox\"", "CBS2210.FC6534",
            catalogId = "tag-heuer-carrera-chronograph-39-mm-glassbox-cbs2210-fc6534", collectionItemId = glassbox, targetPrice = 7_000.0,
        )
        prices.getTracker(gbTracker)?.let { prices.upsertTracker(it.copy(lastBestPrice = 6_950.0, lastBestSource = "Henne Jewelers", lastMedianPrice = 7_100.0, lowestEverPrice = 6_950.0, lastCheckedAt = now - 25 * 60_000)) }
        prices.replaceOffers(
            gbTracker,
            listOf(
                PriceOfferEntity(trackerId = gbTracker, sourceId = "shops", sourceName = "Shop websites", seller = "Henne Jewelers", title = "TAG Heuer Carrera Chronograph 39 mm CBS2210.FC6534", price = 6_950.0, currency = "USD", url = "https://www.hennejewelers.com/", reputable = true, reputationNote = "Henne Jewelers · Authorized dealer"),
            ),
        )

        val stories = listOf(
            Triple("Introducing: Grand Seiko's new Evolution 9 hi-beat in Mount Iwate blue", NewsCategory.LAUNCH, "Monochrome"),
            Triple("Tudor unveils the Black Bay 58 in 18k gold for 2027", NewsCategory.LAUNCH, "Fratello"),
            Triple("Hands-on review: the Omega Speedmaster Moonwatch, two years later", NewsCategory.REVIEW, "Monochrome"),
            Triple("The best dive watches under $5,000, from Tudor to Oris", NewsCategory.REVIEW, "Teddy Baldassarre"),
            Triple("Phillips Geneva: a Patek Philippe 2499 sells for CHF 9.1 million", NewsCategory.AUCTION, "Time+Tide"),
            Triple("Swiss watch exports rise 4% in November", NewsCategory.INDUSTRY, "WatchPro"),
            Triple("Everything we expect from Watches and Wonders 2027", NewsCategory.EVENT, "aBlogtoWatch"),
        )
        c.database.newsDao().insertAll(
            stories.mapIndexed { i, (title, cat, source) ->
                NewsArticleEntity(
                    id = "seed-$i", title = title, url = "https://example.com/$i", sourceName = source, feedId = "seed",
                    summary = "A closer look at what's new, how it wears and what it costs.", publishedAt = now - (i + 1) * 3 * 3_600_000L, category = cat,
                )
            },
        )
    }

    @Test
    fun phone() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        tour("phone", wide = false)
    }

    @Test
    fun googlebook() {
        RuntimeEnvironment.setQualifiers("w1280dp-h800dp-land-mdpi")
        tour("googlebook", wide = true)
    }

    @Test
    fun `dark mode`() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-night-xhdpi")
        runBlocking { app.container.settings.setThemeMode(ThemeMode.DARK) }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("Speedmaster")
            compose.shot("phone-24-dark-collection")
            compose.clickText("Wanted", exact = true)
            compose.waitForText("Deals now")
            compose.shot("phone-25-dark-wanted")
        }
    }

    @Test
    fun `keyboard shortcuts move between tabs`() {
        RuntimeEnvironment.setQualifiers("w1280dp-h800dp-land-mdpi")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun ctrl(key: Int) {
                var handled = false
                scenario.onActivity { handled = it.dispatchKeyShortcutEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, 0, KeyEvent.META_CTRL_ON)) }
                assertTrue("Ctrl + ${KeyEvent.keyCodeToString(key)} was not handled", handled)
                compose.waitForIdle()
            }
            compose.waitForText("Speedmaster")
            ctrl(KeyEvent.KEYCODE_2)
            compose.waitForText("Deals now")
            ctrl(KeyEvent.KEYCODE_5)
            compose.waitForText("Grand Seiko's new Evolution 9")
            ctrl(KeyEvent.KEYCODE_6)
            compose.waitForText("Prices followed")
            ctrl(KeyEvent.KEYCODE_3)
            compose.waitForText("Browse by brand")
            var unhandled = true
            scenario.onActivity { unhandled = !it.dispatchKeyShortcutEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Q, 0, KeyEvent.META_CTRL_ON)) }
            assertTrue("Ctrl + Q is not a Watch-Watcher shortcut", unhandled)
        }
    }

    @Test
    fun `settings show the Google backup once signed in`() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        runBlocking {
            app.container.settings.setGoogleAccount("collector@example.com", "Alex Collector")
            app.container.settings.recordBackup(System.currentTimeMillis() - 5 * 60_000, "hash", "2026-12-10T10:00:00.000Z")
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitForText("Speedmaster")
                compose.onAllNodes(hasContentDescription("Settings")).onFirst().performClick()
                compose.waitForText("collector@example.com")
                compose.waitForText("Backed up 5 min")
                compose.waitForText("Back up now")
                compose.shot("phone-15-google-signed-in")
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.clickText("Profile", exact = true)
                compose.waitForText("Alex Collector")
                compose.waitForText("Backed up 5 min")
                compose.shot("phone-19-profile-signed-in")
            }
        } finally {
            runBlocking { app.container.settings.signOutGoogle() } // settings outlive the test
        }
    }

    @Test
    fun `accuracy, comparing two watches and the insurance report`() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        runBlocking {
            val c = app.container
            val bb58 = c.collection.items.first().first { it.model.startsWith("Black Bay") && it.status == OwnershipStatus.OWNED }
            val hour = 3_600_000L
            val start = System.currentTimeMillis() - 6 * 24 * hour
            listOf(0 to 1.0, 2 to 5.8, 4 to 10.6, 6 to 15.4).forEachIndexed { i, (d, offset) ->
                c.collection.addReading(AccuracyReadingEntity(itemId = bb58.id, takenAt = start + d * 24 * hour, offsetMs = (offset * 1000).toLong(), startsRun = i == 0))
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { _ ->
            compose.waitForText("Speedmaster")
            compose.scrollToText("Black Bay Fifty-Eight")
            compose.clickText("Black Bay Fifty-Eight")
            compose.waitForText("Days worn")
            compose.scrollToText("Check accuracy")
            compose.waitForText("+2.4 s/day")
            compose.shot("phone-20-accuracy")

            compose.onAllNodes(hasContentDescription("Compare with another watch")).onFirst().performClick()
            compose.waitForText("Your watches")
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Submariner")
            compose.mainClock.advanceTimeBy(1_000)
            // Scrolled into view first: near the bottom of the list it can sit half under the bottom bar.
            compose.onAllNodes(hasText("Rolex Submariner Date")).onFirst().performScrollTo().performClick()
            compose.waitForIdle()
            compose.waitForText("Case diameter")
            compose.shot("phone-21-compare")
            compose.scrollToText("Best price now")
            compose.shot("phone-22-compare-prices")
            compose.onAllNodes(hasContentDescription("Back")).onFirst().performClick()
            compose.waitForIdle()
            compose.onAllNodes(hasContentDescription("Back")).onFirst().performClick()
            compose.waitForIdle()

            compose.clickText("Profile", exact = true)
            compose.waitForText("Prices followed")
            compose.scrollToText("Share PDF")
            compose.shot("phone-23-insurance-report")
        }
    }

    @Test
    fun `sharing, friends, videos and guides on a phone`() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        social("phone", wide = false)
    }

    @Test
    fun `sharing, friends, videos and guides on a Googlebook`() {
        RuntimeEnvironment.setQualifiers("w1280dp-h800dp-land-mdpi")
        social("googlebook", wide = true)
    }

    private fun social(prefix: String, wide: Boolean) {
        val c = app.container
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val videos = listOf(
            CreatorVideo("aaaaaaaaaa1", "Tudor Black Bay 58 Review: Still the One to Beat?", "Teddy Baldassarre", now - 20 * hour, 412_000),
            CreatorVideo("aaaaaaaaaa2", "How a Mechanical Watch Really Works", "Wristwatch Revival", now - 50 * hour, 268_000),
            CreatorVideo("aaaaaaaaaa3", "Fixing a Flea-Market Omega", "Wristwatch Revival", now - 90 * hour, 1_240_000),
            CreatorVideo("aaaaaaaaaa4", "10 Watches I Would Buy Again", "Bark and Jack", now - 6 * hour, 88_000),
        )
        File(app.cacheDir, "videos").apply { mkdirs() }.resolve("latest.json")
            .writeText(Http.json.encodeToString(VideoShelf.serializer(), VideoShelf(now, videos)))
        fun used(id: Long, brand: String, name: String, price: Double, was: Double? = null, vintage: Boolean = false, reference: String = "", days: Int = 1) =
            PreOwnedWatch(id, brand, name, price, was, "https://www.analogshift.com/products/w$id", null, now - days * 24 * hour, vintage, reference)
        val stock = File(app.cacheDir, "pre-owned.json")
        stock.writeText(
            Http.json.encodeToString(
                PreOwnedStock.serializer(),
                PreOwnedStock(
                    now, "USD",
                    listOf(
                        used(1, "Patek Philippe", "Aquanaut", 89_500.0, reference = "5167A-001"),
                        used(2, "Rolex", "Submariner Date", 13_750.0, reference = "126610LN", days = 2),
                        used(3, "Omega", "Speedmaster Professional 'Ed White'", 8_770.0, was = 10_500.0, vintage = true, days = 5),
                        used(4, "Cartier", "Tank Américaine", 26_950.0, vintage = true, days = 6),
                        used(5, "Seiko", "'Blue Pogue' Chronograph", 1_750.0, was = 2_250.0, vintage = true, reference = "6139-6002", days = 9),
                        used(6, "IWC", "Pilot's Watch Chronograph", 4_750.0, reference = "IW377701", days = 12),
                    ),
                ),
            ),
        )
        val alex = FriendList(
            "alex1", "Alex", now - 3 * hour,
            owned = listOf(
                ListedWatch("Omega", "Speedmaster Moonwatch Professional", "310.30.42.50.01.001", "omega-speedmaster-moonwatch-professional-310-30-42-50-01-001"),
                ListedWatch("Rolex", "Submariner Date", "126610LN"), ListedWatch("Smiths", "Everest"),
            ),
            wanted = listOf(ListedWatch("Tudor", "Black Bay Fifty-Eight", "M79030N-0001")),
        )
        val before = c.codeScanner
        c.codeScanner = CodeScanner { _, onResult -> onResult(ScanResult.Read(FriendCode.encode(alex))) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun back() {
                    scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                    compose.waitForIdle()
                }
                fun closeSheet(shows: String) {
                    Espresso.pressBack()
                    compose.waitForIdle()
                    compose.waitUntil(15_000) { compose.onAllNodesWithText(shows, substring = true).fetchSemanticsNodes().isEmpty() }
                }
                compose.waitForText("Speedmaster")
                compose.onAllNodes(hasContentDescription("Share my watches")).onFirst().performClick()
                compose.waitForText("Your name, as friends see it")
                compose.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("Sam")
                compose.waitForIdle()
                compose.shot("$prefix-26-share-list")
                compose.onAllNodes(hasText("QR code") and hasClickAction()).onFirst().performScrollTo().performClick()
                compose.waitForText("Your friend opens Watch-Watcher")
                compose.waitUntil(20_000) { compose.onAllNodes(hasContentDescription("QR code for your watch list")).fetchSemanticsNodes().isNotEmpty() }
                compose.shot("$prefix-27-list-qr")
                closeSheet("Your friend opens Watch-Watcher")

                compose.scrollToText("Black Bay Fifty-Eight")
                compose.clickText("Black Bay Fifty-Eight")
                compose.waitForText("Days worn")
                compose.onAllNodes(hasContentDescription("Share")).onFirst().performClick()
                compose.waitForText("Share this watch")
                compose.waitUntil(20_000) { compose.onAllNodes(hasContentDescription("The picture that will be shared")).fetchSemanticsNodes().isNotEmpty() }
                compose.shot("$prefix-28-share-watch")
                compose.onAllNodes(hasText("QR code") and hasClickAction()).onFirst().performScrollTo().performClick()
                compose.waitForText("Any phone's camera can scan this")
                compose.waitUntil(20_000) { compose.onAllNodes(hasContentDescription("QR code for", substring = true)).fetchSemanticsNodes().isNotEmpty() }
                compose.shot("$prefix-29-watch-qr")
                closeSheet("Any phone's camera can scan this")
                back()

                compose.clickText("Profile", exact = true)
                compose.waitForText("Prices followed")
                compose.scrollToText("Friends' watches")
                compose.clickText("Friends' watches")
                compose.waitForText("No friends added yet")
                compose.shot("$prefix-30-friends-empty")
                compose.clickText("Scan a code")
                compose.waitForText("Add Alex to your friends?")
                compose.clickText("Add", exact = true)
                compose.waitForText("Owned · 3")
                compose.waitForText("You own this too")
                compose.shot("$prefix-31-friend")
                compose.clickText("In common ·")
                compose.waitForText("You both own")
                compose.waitForText("Alex owns one you want")
                compose.shot("$prefix-32-in-common")
                back()
                compose.waitForText("in common")
                compose.shot("$prefix-33-friends")

                compose.clickText("News", exact = true)
                compose.waitForText("Grand Seiko's new Evolution 9")
                compose.clickText("Videos", exact = true)
                compose.waitForText("Fixing a Flea-Market Omega")
                compose.shot("$prefix-34-videos")
                compose.onAllNodes(hasScrollToNodeAction() and hasAnyChild(hasText("Newest"))).onFirst().performScrollToNode(hasText("Learn"))
                compose.clickText("Learn", exact = true)
                compose.waitUntil(15_000) { compose.onAllNodesWithText("Fixing a Flea-Market Omega").fetchSemanticsNodes().isEmpty() }
                compose.waitForText("How a Mechanical Watch Really Works")
                compose.clickText("Guides", exact = true)
                compose.waitForText("from Teddy Baldassarre")
                compose.shot("$prefix-35-guides")
                compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Black Bay")
                compose.waitForText("Black Bay")

                compose.clickText("Prices", exact = true)
                compose.waitForText("Price tracker")
                compose.clickText("Pre-owned", exact = true)
                compose.waitForText("6 watches in stock")
                compose.waitForText("Aquanaut")
                compose.shot("$prefix-36-pre-owned")
                // The one on the Wanted list.
                compose.clickText("On your Wanted list · 1", exact = true)
                compose.waitUntil(15_000) { compose.onAllNodesWithText("Aquanaut").fetchSemanticsNodes().isEmpty() }
                compose.waitForText("Submariner Date")
                compose.clickText("On your Wanted list · 1", exact = true)
                compose.waitForText("Aquanaut")
                compose.onAllNodes(hasText("Marked down") and hasClickAction()).onFirst().performScrollTo().performClick()
                compose.waitUntil(15_000) { compose.onAllNodesWithText("Aquanaut").fetchSemanticsNodes().isEmpty() }
                compose.waitForText("'Blue Pogue' Chronograph")
                compose.onAllNodes(hasText("'Blue Pogue' Chronograph")).onFirst().performTouchInput { longClick() }
                compose.waitForText("Find this model elsewhere")
                compose.shot("$prefix-37-pre-owned-menu")
            }
        } finally {
            c.codeScanner = before
            File(app.cacheDir, "videos").deleteRecursively()
            stock.delete()
        }
    }

    @Test
    fun `tapping the search field opens the on-screen keyboard`() {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText("Speedmaster")
            compose.clickText("Search", exact = true)
            compose.waitForText("Browse by brand")
            val field = compose.onAllNodes(hasSetTextAction()).onFirst()
            field.performClick() // a finger tap, so the app is in touch mode as on a phone
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            field.assertIsFocused()
            var editing = false
            var keyboardShown = false
            scenario.onActivity { activity ->
                editing = activity.window.decorView.anyView { it.onCheckIsTextEditor() }
                keyboardShown = shadowOf(activity.getSystemService(InputMethodManager::class.java)).isSoftInputVisible
            }
            assertTrue("The search field took focus but didn't start typing", editing)
            assertTrue("The on-screen keyboard didn't open", keyboardShown)
            field.performTextInput("sub")
            compose.waitForText("124060")
        }
    }

    private fun View.anyView(test: (View) -> Boolean): Boolean =
        test(this) || (this is ViewGroup && (0 until childCount).any { getChildAt(it).anyView(test) })

    private fun tour(prefix: String, wide: Boolean) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun back() {
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.waitForIdle()
            }
            compose.waitForText("Speedmaster")
            compose.shot("$prefix-01-collection")

            compose.clickText("Wanted", exact = true)
            compose.waitForText("Deals now")
            compose.shot("$prefix-02-wanted")

            compose.clickText("Search", exact = true)
            compose.waitForText("Browse by brand")
            compose.shot("$prefix-03-search")

            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("sub")
            compose.waitForText("124060")
            compose.waitForText("Rolex Submariner")
            compose.shot("$prefix-04-search-suggestions")

            compose.onAllNodes(hasSetTextAction()).onFirst().performTextClearance()
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("pepsi")
            compose.waitForText("126710BLRO")
            compose.waitForText("1 watch") // the count updates last; earlier the screen can still show the "sub" search
            compose.shot("$prefix-05-search-nickname")

            compose.clickText("GMT-Master II")
            compose.waitForText("Overview")
            compose.waitForText("At a glance")
            compose.shot("$prefix-06-watch")
            compose.clickText("Specs", exact = true)
            compose.waitForText("Water resistance")
            compose.shot("$prefix-07-specs")
            compose.clickLastText("Prices")
            compose.waitForText("Where to buy")
            compose.onAllNodesWithText("Your dealer", substring = true).onFirst().performScrollTo()
            compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.3f) }
            compose.waitForIdle()
            compose.shot("$prefix-08-where-to-buy")
            back()

            compose.clickText("Prices", exact = true)
            compose.waitForText("Submariner Date")
            compose.shot("$prefix-09-prices")
            compose.clickText("Submariner Date")
            compose.waitForText("Bob's Watches")
            compose.shot("$prefix-10-tracker")
            back()

            compose.clickText("News", exact = true)
            compose.waitForText("Grand Seiko's new Evolution 9")
            compose.shot("$prefix-11-news")

            compose.clickText("Profile", exact = true)
            compose.waitForText("Prices followed")
            compose.shot("$prefix-17-profile")
            compose.onAllNodes(hasText("Change")).onFirst().performScrollTo().performClick()
            compose.waitForText("Only shops on your list appear here")
            compose.shot("$prefix-18-dealer-picker")
            // Back closes the picker without changing the dealer. The sheet is a window of its own, so
            // Back goes to it, as on a phone, rather than to the app's screen underneath.
            Espresso.pressBack()
            compose.waitForIdle()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Only shops on your list appear here").fetchSemanticsNodes().isEmpty() }

            compose.onAllNodes(hasContentDescription("Settings")).onFirst().performClick()
            compose.waitForText("Sign in with Google")
            compose.shot("$prefix-14-google-account")
            // Palettes: pick one, show it, then go back to the default so later screens match.
            compose.onAllNodesWithText("Colors").onFirst().performScrollTo()
            compose.clickText("Burgundy", exact = true)
            compose.waitForIdle()
            compose.onAllNodesWithText("Colors").onFirst().performScrollTo()
            compose.shot("$prefix-16-colors")
            compose.clickText("Horology teal", exact = true)
            compose.waitForIdle()
            compose.waitForText("Henne Jewelers")
            compose.onAllNodesWithText("Pre-owned specialists").onFirst().performScrollTo()
            compose.waitForIdle()
            compose.shot("$prefix-12-settings-shops")
            back()

            if (wide) {
                compose.clickText("Collection", exact = true)
                compose.clickText("Speedmaster Moonwatch")
                compose.waitForText("Days worn")
                compose.shot("$prefix-13-owned-watch")
            }
        }
    }

    private fun ComposeTestRule.waitForText(text: String) {
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun ComposeTestRule.clickText(text: String, exact: Boolean = false) {
        waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText(text, substring = !exact)).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasText(text, substring = !exact)).onFirst().performClick()
        waitForIdle()
    }

    /** Clicks the last exact match that isn't a bottom bar or rail item, e.g. a watch page's own tab. */
    private fun ComposeTestRule.clickLastText(text: String) {
        val onScreen = hasText(text) and !hasTestTag(NAV_ITEM_TAG)
        waitUntil(timeoutMillis = 15_000) { onAllNodes(onScreen).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(onScreen).onLast().performClick()
        waitForIdle()
    }

    /** Scrolls whichever list holds [text] until it's on screen. */
    private fun ComposeTestRule.scrollToText(text: String) {
        val onPage = onAllNodesWithText(text, substring = true)
        val lists = onAllNodes(hasScrollToNodeAction())
        val scrolled = (onPage.fetchSemanticsNodes().isNotEmpty() && runCatching { onPage.onFirst().performScrollTo() }.isSuccess) ||
            (0 until lists.fetchSemanticsNodes().size).any { i -> runCatching { lists[i].performScrollToNode(hasText(text, substring = true)) }.isSuccess }
        assertTrue("Couldn't scroll to $text", scrolled)
        waitForIdle()
    }

    private fun ComposeTestRule.shot(name: String) {
        onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }
}
