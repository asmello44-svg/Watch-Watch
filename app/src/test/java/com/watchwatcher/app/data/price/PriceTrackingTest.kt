package com.watchwatcher.app.data.price

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.collection.CollectionRepository
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Price checks against a real (in-memory) database, with a fake shop and a fake notification shade. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class PriceTrackingTest {

    private lateinit var db: WatchDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var prices: PriceRepository
    private val shop = FakeShop()
    private val shade = FakeShade()

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context)
        settings.resetShops()
        settings.setCurrency("USD")
        settings.setNotifySales(true)
        settings.setNotifyPriceDrops(true)
        settings.setSaleThreshold(5)
        prices = PriceRepository(
            Http(OkHttpClient()), db.priceDao(), db.collectionDao(), db.catalogDao(), settings,
            alerts = shade, sources = listOf(shop),
        )
    }

    @After
    fun tearDown() = runBlocking {
        db.close()
        settings.setCurrency("USD") // settings outlive the test; leave the default for the next one
    }

    private suspend fun newTracker(catalogId: String? = "tudor-bb58") =
        prices.createTracker("Tudor", "Black Bay 58", "M79030N-0001", catalogId = catalogId)

    private suspend fun tracker(id: Long): PriceTrackerEntity? = db.priceDao().getTracker(id)

    @Test
    fun `an alert is only remembered once it has been shown`() = runBlocking {
        val id = newTracker()
        shop.price(4500.0, was = 5000.0)

        shade.allow = false // notifications switched off, or the check ran with the app open and no permission
        prices.refresh(id)
        assertEquals(1, shade.shown.size + shade.refused)
        assertNull("nothing was shown, so the sale is still news", tracker(id)!!.lastNotifiedPrice)

        shade.allow = true
        val outcome = prices.refresh(id)!!
        assertTrue(outcome.alerted is DealEvent.OnSale)
        assertEquals(1, shade.shown.size)
        assertEquals(4500.0, tracker(id)!!.lastNotifiedPrice!!, 0.001)

        prices.refresh(id)
        assertEquals("the same sale isn't announced twice", 1, shade.shown.size)
    }

    @Test
    fun `a new sale after the price went back up is announced`() = runBlocking {
        val id = newTracker()
        shop.price(4000.0, was = 4600.0)
        prices.refresh(id)
        assertEquals(1, shade.shown.size)

        shop.price(4600.0) // sale over
        prices.refresh(id)
        assertNull(tracker(id)!!.lastNotifiedPrice)
        assertEquals(1, shade.shown.size)

        shop.price(4200.0, was = 4600.0) // a new sale, dearer than the first but still a deal
        prices.refresh(id)
        assertEquals(2, shade.shown.size)
        assertTrue(shade.shown.last() is DealEvent.OnSale)
    }

    @Test
    fun `changes made during a check are kept`() = runBlocking {
        val id = newTracker()
        shop.price(3900.0)
        shop.during = { db.priceDao().upsertTracker(tracker(id)!!.copy(targetPrice = 4000.0, notifyOnSale = false)) }

        val outcome = prices.refresh(id)!!

        val saved = tracker(id)!!
        assertEquals(4000.0, saved.targetPrice!!, 0.001)
        assertEquals(false, saved.notifyOnSale)
        assertEquals(3900.0, saved.lastBestPrice!!, 0.001)
        assertTrue("the new target is used for this check's alerts", outcome.alerted is DealEvent.BelowTarget)
    }

    @Test
    fun `a tracker deleted during a check stays deleted`() = runBlocking {
        val id = newTracker()
        shop.price(3900.0)
        shop.during = { db.priceDao().deleteTracker(tracker(id)!!) }

        assertNull(prices.refresh(id))
        assertNull(tracker(id))
        assertTrue(db.priceDao().allTrackers().isEmpty())
    }

    @Test
    fun `prices in another currency are not compared`() = runBlocking {
        settings.setCurrency("EUR")
        val id = newTracker()
        shop.price(3000.0, was = 4000.0, currency = "USD")

        val outcome = prices.refresh(id)!!

        assertTrue(outcome.offers.isEmpty())
        assertNull(outcome.tracker.lastBestPrice)
        assertTrue(outcome.tracker.lastError.orEmpty().contains("USD"))
        assertTrue(shade.shown.isEmpty() && shade.refused == 0)
    }

    @Test
    fun `tracking a watch twice reuses its tracker`() = runBlocking {
        val first = newTracker()
        val second = prices.createTracker("Tudor", "Black Bay 58", "M79030N-0001", catalogId = "tudor-bb58", trackedUrls = listOf("https://www.jomashop.com/bb58.html"))

        assertEquals(first, second)
        val all = db.priceDao().allTrackers()
        assertEquals(1, all.size)
        assertEquals(listOf("https://www.jomashop.com/bb58.html"), all.single().trackedUrls)
    }

    @Test
    fun `removing a watch from Wanted stops its price alerts`() = runBlocking {
        val collection = CollectionRepository(db.collectionDao(), db.priceDao())
        val wantedId = collection.save(CollectionItemEntity(catalogId = "tudor-bb58", brand = "Tudor", model = "Black Bay 58", reference = "M79030N-0001", status = OwnershipStatus.WISHLIST))
        prices.trackWanted(collection.get(wantedId)!!)
        assertEquals(1, db.priceDao().allTrackers().size)

        collection.delete(collection.get(wantedId)!!)
        assertTrue(db.priceDao().allTrackers().isEmpty())

        // An owned watch's tracker is the user's own: it is kept, just no longer linked.
        val ownedId = collection.save(CollectionItemEntity(brand = "Omega", model = "Speedmaster", reference = "310.30.42.50.01.001", status = OwnershipStatus.OWNED))
        val trackerId = prices.createTracker("Omega", "Speedmaster", "310.30.42.50.01.001", collectionItemId = ownedId)
        collection.delete(collection.get(ownedId)!!)
        assertNotNull(tracker(trackerId))
        assertNull(tracker(trackerId)!!.collectionItemId)
    }

    @Test
    fun `a page two sources find keeps the price from before the sale`() = runBlocking {
        fun source(sourceId: String, was: Double?) = object : PriceSource {
            override val id = sourceId
            override val displayName = sourceId
            override fun isConfigured(ctx: PriceSourceContext) = true
            override suspend fun search(query: PriceQuery, ctx: PriceSourceContext) = listOf(
                FoundOffer(
                    sourceId = id, sourceName = id, seller = "Shinola", title = "Shinola Runwell Watch - Black", price = 600.0, originalPrice = was,
                    currency = "USD", condition = null, url = "https://www.shinola.com/products/runwell-watch-black-41mm", imageUrl = null,
                    matchText = "S0110000020",
                ),
            )
        }
        val both = PriceRepository(
            Http(OkHttpClient()), db.priceDao(), db.collectionDao(), db.catalogDao(), settings,
            alerts = shade, sources = listOf(source("official", null), source("shops", 750.0)),
        )
        val offer = both.refresh(both.createTracker("Shinola", "Runwell 41mm Black", "S0110000020"))!!.offers.single()
        assertEquals(750.0, offer.originalPrice!!, 0.0)
        assertEquals(20, (shade.shown.single() as DealEvent.OnSale).percent)
    }

    /** A reputable dealer whose price the test sets. */
    private class FakeShop : PriceSource {
        override val id = "official" // skips the title check, like the brand's own page
        override val displayName = "Fake shop"
        var offer: FoundOffer? = null
        var during: suspend () -> Unit = {}

        fun price(price: Double, was: Double? = null, currency: String = "USD") {
            offer = FoundOffer(
                sourceId = id, sourceName = displayName, seller = "Jomashop", title = "Tudor Black Bay 58 M79030N-0001",
                price = price, originalPrice = was, currency = currency, condition = "New",
                url = "https://www.jomashop.com/tudor-bb58.html", imageUrl = null,
            )
        }

        override fun isConfigured(ctx: PriceSourceContext) = true

        override suspend fun search(query: PriceQuery, ctx: PriceSourceContext): List<FoundOffer> {
            during()
            return listOfNotNull(offer)
        }
    }

    private class FakeShade : PriceAlertPoster {
        var allow = true
        val shown = mutableListOf<DealEvent>()
        var refused = 0

        override fun post(tracker: PriceTrackerEntity, event: DealEvent): Boolean {
            if (allow) shown += event else refused++
            return allow
        }
    }
}
