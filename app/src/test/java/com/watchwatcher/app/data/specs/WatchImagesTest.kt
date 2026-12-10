package com.watchwatcher.app.data.specs

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.catalog.CatalogRepository
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.settings.SettingsRepository
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Watch pictures from the brand's product page, against a local web server and an in-memory database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class WatchImagesTest {

    private lateinit var db: WatchDatabase
    private lateinit var server: MockWebServer
    private lateinit var images: WatchImages
    private var clock = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).allowMainThreadQueries().build()
        val http = Http(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build())
        val catalog = CatalogRepository(context, db.catalogDao(), http, SettingsRepository(context))
        images = WatchImages(db.catalogDao(), ManufacturerSpecsService(http, catalog), now = { clock })
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    private suspend fun watch(id: String = "rolex-submariner-date-126610ln", brand: String = "Rolex", page: String? = server.url("/watches/m126610ln-0001").toString(), image: String? = null) =
        CatalogWatchEntity(id = id, brand = brand, model = "Submariner Date", reference = "126610LN", manufacturerUrl = page, imageUrl = image)
            .also { db.catalogDao().upsert(it) }

    private fun page(head: String) = MockResponse().setHeader("Content-Type", "text/html").setBody("<html><head>$head</head><body><h1>Watch</h1></body></html>")

    @Test
    fun `the product picture on the brand's page is used`() = runBlocking {
        server.enqueue(
            page(
                """<meta property="og:image" content="https://cdn.example.com/brand-logo.png">
                <script type="application/ld+json">{"@context":"https://schema.org","@type":"Product","name":"Submariner Date","sku":"m126610ln-0001","image":["/images/m126610ln-0001.webp"]}</script>""",
            ),
        )
        val w = watch()

        val found = images.fill(w, searchSitemaps = false)

        assertEquals(server.url("/images/m126610ln-0001.webp").toString(), found)
        val saved = db.catalogDao().get(w.id)!!
        assertEquals(found, saved.imageUrl)
        assertEquals(clock, saved.imageCheckedAt)
        assertEquals("still updated by the catalog", CatalogWatchEntity.SOURCE_BUNDLED, saved.source)
    }

    @Test
    fun `a page whose only picture is the brand's logo is tried again two weeks later`() = runBlocking {
        server.enqueue(page("""<meta property="og:image" content="https://cdn.example.com/assets/rolex-logo.png">"""))
        val w = watch()

        assertNull(images.fill(w, searchSitemaps = false))
        assertEquals(clock, db.catalogDao().get(w.id)!!.imageCheckedAt)

        clock += day
        assertNull(images.fill(db.catalogDao().get(w.id)!!, searchSitemaps = false))
        assertEquals("not asked again the next day", 1, server.requestCount)

        clock += 14 * day
        server.enqueue(page("""<meta property="og:image" content="https://cdn.example.com/m126610ln-0001.jpg">"""))
        assertEquals("https://cdn.example.com/m126610ln-0001.jpg", images.fill(db.catalogDao().get(w.id)!!, searchSitemaps = false))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `when the brand's site can't be reached the watch is tried again next time`() = runBlocking {
        val w = watch(page = "http://127.0.0.1:1/watches/m126610ln-0001")
        assertNull(images.fill(w, searchSitemaps = false))
        assertNull(db.catalogDao().get(w.id)!!.imageCheckedAt)
    }

    @Test
    fun `a missing page counts as searched`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        val w = watch()
        assertNull(images.fill(w, searchSitemaps = false))
        assertEquals(clock, db.catalogDao().get(w.id)!!.imageCheckedAt)
    }

    @Test
    fun `watches with a picture and lookups needing Wi-Fi on mobile data are left alone`() = runBlocking {
        val pictured = watch(id = "a", image = "https://example.com/mine.jpg")
        assertEquals("https://example.com/mine.jpg", images.fill(pictured, searchSitemaps = false))
        val noPage = watch(id = "b", page = null)
        assertNull(images.fill(noPage, searchSitemaps = false))
        assertNull("waits for Wi-Fi rather than giving up", db.catalogDao().get("b")!!.imageCheckedAt)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `the background pass starts with watches in the collection and skips unknown brands`() = runBlocking {
        watch(id = "aaa", brand = "Acme", page = null)
        watch(id = "zzz", brand = "Zenith", page = null)
        db.collectionDao().insert(CollectionItemEntity(catalogId = "zzz", brand = "Zenith", model = "Defy", status = OwnershipStatus.OWNED))

        assertEquals(listOf("zzz", "aaa"), db.catalogDao().missingImages(checkedBefore = clock, limit = 5).map { it.id })

        // An unknown brand has no website to search: it is marked as searched rather than retried every run.
        images.fill("aaa", searchSitemaps = true)
        assertNotNull(db.catalogDao().get("aaa")!!.imageCheckedAt)
        assertEquals(listOf("zzz"), db.catalogDao().missingImages(checkedBefore = clock - WatchImages.RETRY_AFTER_MS, limit = 5).map { it.id })
    }

    @Test
    fun `sitemap pages are matched by reference, English first`() {
        val w = CatalogWatchEntity(id = "x", brand = "Rolex", model = "Submariner Date", reference = "126610LN")
        val pages = listOf(
            "https://www.rolex.com/de/watches/submariner/m126610ln-0001",
            "https://www.rolex.com/en-us/watches/submariner/m126610ln-0001",
            "https://www.rolex.com/en-us/watches/submariner/m126610lv-0002",
        )
        assertEquals("https://www.rolex.com/en-us/watches/submariner/m126610ln-0001", ManufacturerSpecsService.matchProductPage(pages, w))
        assertNull(ManufacturerSpecsService.matchProductPage(pages, w.copy(reference = "124060")))
    }

    @Test
    fun `logos and icons are not watch pictures`() {
        assertTrue(ManufacturerSpecsService.looksLikeWatchPicture("https://media.rolex.com/image/upload/m126610ln-0001.webp?w=800"))
        assertFalse(ManufacturerSpecsService.looksLikeWatchPicture("https://www.tudorwatch.com/assets/logo-tudor.png"))
        assertFalse(ManufacturerSpecsService.looksLikeWatchPicture("https://www.omegawatches.com/favicon.ico"))
        assertFalse(ManufacturerSpecsService.looksLikeWatchPicture("https://example.com/crown.svg"))
        assertFalse(ManufacturerSpecsService.looksLikeWatchPicture("data:image/png;base64,AAAA"))
    }
}
