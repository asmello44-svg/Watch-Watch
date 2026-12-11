package com.watchwatcher.app.data.catalog

import com.watchwatcher.app.data.news.NewsRepository
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.settings.SettingsRepository
import java.net.Proxy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Catalog, search, saved news and shop settings against a real (in-memory) database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class CatalogDatabaseTest {

    private lateinit var context: Context
    private lateinit var db: WatchDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var catalog: CatalogRepository

    private val submariner = CatalogWatchDto(
        brand = "Rolex", model = "Submariner Date", reference = "126610LN",
        caseDiameterMm = 41.0, movement = "Calibre 3235", powerReserveHours = 70,
        description = "The reference among divers' watches.",
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context)
        catalog = CatalogRepository(context, db.catalogDao(), Http(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()), settings)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `adding a watch by hand keeps the catalog entry it matches`() = runBlocking {
        catalog.upsert(submariner.toEntity(CatalogWatchEntity.SOURCE_BUNDLED))

        val id = catalog.addCustom(CatalogWatchDto(brand = "Rolex", model = "Submariner Date", reference = "126610LN", imageUrl = "https://example.com/sub.jpg"))

        val entry = catalog.get(id)!!
        assertEquals(41.0, entry.caseDiameterMm!!, 0.001)
        assertEquals("Calibre 3235", entry.movement)
        assertEquals("The reference among divers' watches.", entry.description)
        assertEquals("still updated by the catalog", CatalogWatchEntity.SOURCE_BUNDLED, entry.source)
        assertEquals("a missing picture is filled in", "https://example.com/sub.jpg", entry.imageUrl)
        assertTrue(id !in db.catalogDao().locallyEnrichedIds())
    }

    @Test
    fun `a reference typed with other punctuation is found`() = runBlocking {
        catalog.upsert(submariner.toEntity(CatalogWatchEntity.SOURCE_BUNDLED))
        val id = CatalogIds.idFor("Rolex", "Submariner Date", "126610LN")

        listOf("126610-LN", "126610.LN", "Rolex 126610-ln", "126610LN", "126610ln").forEach { q ->
            assertTrue("no result for '$q'", catalog.search(q).any { it.id == id })
        }
    }

    @Test
    fun `a remote catalog identical to the bundled one changes nothing`() = runBlocking {
        val file = CatalogFile(version = 1, watches = listOf(submariner))
        catalog.upsert(submariner.toEntity(CatalogWatchEntity.SOURCE_BUNDLED))
        val before = catalog.get(CatalogIds.idFor("Rolex", "Submariner Date", "126610LN"))!!

        val original = settings.current()
        settings.setCatalogSynced(original.lastCatalogSync, 1) // the app holds the same version
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(Http.json.encodeToString(CatalogFile.serializer(), file)))
            server.start()
            try {
                settings.setCatalogUrl(server.url("/watches.json").toString())
                val result = catalog.syncRemote()
                assertEquals(0, result.added)
                assertEquals(0, result.updated)
            } finally {
                settings.setCatalogUrl(original.catalogUrl)
                settings.setCatalogSynced(original.lastCatalogSync, original.catalogVersion)
            }
        }
        assertEquals("entry left untouched", before, catalog.get(before.id))
    }

    @Test
    fun `an online database older than the one in the app changes nothing`() = runBlocking {
        val corrected = submariner.copy(description = "Corrected in the newer list.")
        catalog.upsert(corrected.toEntity(CatalogWatchEntity.SOURCE_BUNDLED))
        val original = settings.current()
        settings.setCatalogSynced(original.lastCatalogSync, 7)
        val older = CatalogFile(
            version = 4,
            watches = listOf(submariner, CatalogWatchDto(brand = "Rolex", model = "Explorer", reference = "124270")),
        )
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(Http.json.encodeToString(CatalogFile.serializer(), older)))
            server.start()
            try {
                settings.setCatalogUrl(server.url("/watches.json").toString())
                val result = catalog.syncRemote()
                assertEquals(CatalogSyncResult(0, 0, 7), result)
                assertEquals(7, settings.current().catalogVersion)
            } finally {
                settings.setCatalogUrl(original.catalogUrl)
                settings.setCatalogSynced(original.lastCatalogSync, original.catalogVersion)
            }
        }
        val id = CatalogIds.idFor("Rolex", "Submariner Date", "126610LN")
        assertEquals("Corrected in the newer list.", catalog.get(id)!!.description)
        assertEquals(null, catalog.get(CatalogIds.idFor("Rolex", "Explorer", "124270")))
    }

    @Test
    fun `a missing online database gives a plain explanation`() = runBlocking {
        catalog.upsert(submariner.toEntity(CatalogWatchEntity.SOURCE_BUNDLED))
        val original = settings.current()
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            server.start()
            try {
                settings.setCatalogUrl(server.url("/watches.json").toString())
                val error = runCatching { catalog.syncRemote() }.exceptionOrNull()
                assertTrue(error is CatalogSyncException)
                assertEquals("The online watch database isn't available at its address yet. The watch already in the app still works.", error!!.message)
            } finally {
                settings.setCatalogUrl(original.catalogUrl)
            }
        }
    }

    @Test
    fun `saved stories stay in Saved however many newer stories arrive`() = runBlocking {
        val dao = db.newsDao()
        val now = System.currentTimeMillis()
        val old = NewsArticleEntity(id = "old", title = "A story worth keeping", url = "https://example.com/old", sourceName = "Fratello", feedId = "fratello", publishedAt = now - 50L * 86_400_000)
        dao.insertAll(listOf(old))
        dao.setBookmarked("old", true)
        dao.insertAll((1..320).map { i -> old.copy(id = "n$i", title = "Story $i", url = "https://example.com/$i", publishedAt = now - i * 60_000L) })

        assertTrue(dao.observeLatest().first().none { it.id == "old" })
        assertEquals(listOf("old"), dao.observeBookmarked().first().map { it.id })
    }

    @Test
    fun `stories from Hodinkee are removed, saved ones included`() = runBlocking {
        val dao = db.newsDao()
        val now = System.currentTimeMillis()
        val keep = NewsArticleEntity(id = "keep", title = "Fratello story", url = "https://www.fratellowatches.com/a", sourceName = "Fratello", feedId = "fratello", publishedAt = now)
        dao.insertAll(
            listOf(
                keep,
                keep.copy(id = "feed", title = "From the old Hodinkee feed", url = "https://news.google.com/rss/articles/x", sourceName = "Hodinkee", feedId = "hodinkee"),
                keep.copy(id = "via-search", title = "Hodinkee via a search feed", url = "https://news.google.com/rss/articles/y", sourceName = "HODINKEE", feedId = "launches"),
                keep.copy(id = "saved", title = "Saved Hodinkee story", url = "https://www.hodinkee.com/articles/z", sourceName = "Watch press", feedId = "industry"),
            ),
        )
        dao.setBookmarked("saved", true)

        NewsRepository(Http(okhttp3.OkHttpClient()), dao, settings).removeExcluded()

        assertEquals(listOf("keep"), dao.observeLatest().first().map { it.id })
        assertTrue(dao.observeBookmarked().first().isEmpty())
    }

    @Test
    fun `resetting the shop list also forgets shops the user added`() = runBlocking {
        settings.setTrustedSellers(Shops.DEFAULT_NAMES - "Jomashop" + "localjeweler.com")
        settings.setShopSites(setOf("localjeweler.com"))

        settings.resetShops()

        val s = settings.current()
        assertEquals(Shops.DEFAULT_NAMES, s.trustedSellers)
        assertTrue(s.shopSites.isEmpty())
    }
}
