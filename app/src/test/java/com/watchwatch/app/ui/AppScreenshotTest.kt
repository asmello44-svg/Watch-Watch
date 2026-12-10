package com.watchwatch.app.ui

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.github.takahirom.roborazzi.captureRoboImage
import com.watchwatch.app.MainActivity
import com.watchwatch.app.WatchWatchApp
import com.watchwatch.app.data.collection.CollectionRepository
import com.watchwatch.app.data.db.CollectionItemEntity
import com.watchwatch.app.data.db.NewsArticleEntity
import com.watchwatch.app.data.db.NewsCategory
import com.watchwatch.app.data.db.OwnershipStatus
import com.watchwatch.app.data.db.PriceOfferEntity
import com.watchwatch.app.data.db.PricePointEntity
import com.watchwatch.app.data.db.WearEntity
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/**
 * Drives the real app (MainActivity, navigation, Room, DataStore) on the JVM and records screenshots
 * for a phone and a Googlebook-sized window. Run with: ./gradlew recordRoborazziDebug
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class AppScreenshotTest {

    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<WatchWatchApp>()

    @Before
    fun seed(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val c = app.container
        c.catalog.ensureSeeded()
        c.settings.setOnboardingDone()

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
            prices.upsertTracker(it.copy(lastBestPrice = 13_850.0, lastBestSource = "Chrono24", lastMedianPrice = 14_600.0, lowestEverPrice = 13_850.0, lastCheckedAt = now - 40 * 60_000))
        }
        prices.replaceOffers(
            trackerId,
            listOf(
                PriceOfferEntity(trackerId = trackerId, sourceId = "serpapi", sourceName = "Google Shopping", seller = "Chrono24", title = "Rolex Submariner Date 126610LN 2024 full set", price = 13_850.0, currency = "USD", url = "https://www.chrono24.com/", reputable = true, reputationNote = "Trusted seller: Chrono24"),
                PriceOfferEntity(trackerId = trackerId, sourceId = "serpapi", sourceName = "Google Shopping", seller = "Bob's Watches", title = "Rolex Submariner 126610LN Black Dial", price = 14_295.0, originalPrice = 15_100.0, currency = "USD", url = "https://www.bobswatches.com/", reputable = true, reputationNote = "Trusted seller: Bob's Watches"),
                PriceOfferEntity(trackerId = trackerId, sourceId = "ebay", sourceName = "eBay", seller = "eBay Authenticity Guarantee", title = "2023 Rolex Submariner Date 41mm 126610LN", price = 14_400.0, currency = "USD", url = "https://www.ebay.com/", reputable = true, reputationNote = "Authenticity Guarantee"),
                PriceOfferEntity(trackerId = trackerId, sourceId = "ebay", sourceName = "eBay", seller = "luxe_deals_88", title = "Rolex Submariner 126610LN", price = 12_100.0, currency = "USD", url = "https://www.ebay.com/", reputable = false),
            ),
        )
        val history = listOf(15_400.0, 15_250.0, 15_300.0, 14_980.0, 14_900.0, 14_700.0, 14_750.0, 14_400.0, 14_200.0, 13_850.0)
        history.forEachIndexed { i, p ->
            prices.insertPricePoint(PricePointEntity(trackerId = trackerId, timestamp = now - (history.size - i) * 6 * day, bestPrice = p, medianPrice = p + 650, offerCount = 12))
        }
        val bbTracker = c.prices.createTracker("Tudor", "Black Bay Fifty-Eight", "M79030N-0001", catalogId = "tudor-black-bay-fifty-eight-m79030n-0001", collectionItemId = bb58)
        prices.getTracker(bbTracker)?.let { prices.upsertTracker(it.copy(lastBestPrice = 3_450.0, lastBestSource = "Jomashop", lastMedianPrice = 3_620.0, lowestEverPrice = 3_450.0, lastCheckedAt = now - 40 * 60_000)) }

        val stories = listOf(
            Triple("Introducing: Grand Seiko's new Evolution 9 hi-beat in Mount Iwate blue", NewsCategory.LAUNCH, "Hodinkee"),
            Triple("Tudor unveils the Black Bay 58 in 18k gold for 2027", NewsCategory.LAUNCH, "Fratello"),
            Triple("Hands-on review: the Omega Speedmaster Moonwatch, two years later", NewsCategory.REVIEW, "Monochrome"),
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

    private fun tour(prefix: String, wide: Boolean) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun back() {
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.waitForIdle()
            }
            compose.waitForText("Speedmaster")
            compose.shot("$prefix-1-collection")

            compose.clickText("Discover", exact = true)
            compose.waitForText("Browse by brand")
            compose.shot("$prefix-2-discover")

            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("submariner")
            compose.waitForText("126610LV")
            compose.shot("$prefix-3-search")

            compose.clickText("Submariner Date")
            compose.waitForText("Overview")
            compose.shot("$prefix-4-watch")
            compose.clickText("Specs", exact = true)
            compose.waitForText("Water resistance")
            compose.shot("$prefix-5-specs")
            back()

            compose.clickText("Prices", exact = true)
            compose.waitForText("Submariner Date")
            compose.shot("$prefix-6-prices")
            compose.clickText("Submariner Date")
            compose.waitForText("Bob's Watches")
            compose.shot("$prefix-7-tracker")
            back()

            compose.clickText("News", exact = true)
            compose.waitForText("Swiss watch exports")
            compose.shot("$prefix-8-news")

            compose.onAllNodes(hasContentDescription("Settings")).onFirst().performClick()
            compose.waitForText("Price sources")
            compose.shot("$prefix-9-settings")
            back()

            if (wide) {
                compose.clickText("Collection", exact = true)
                compose.clickText("Speedmaster Moonwatch")
                compose.waitForText("Days worn")
                compose.shot("$prefix-10-owned-watch")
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

    private fun ComposeTestRule.shot(name: String) {
        onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }
}
