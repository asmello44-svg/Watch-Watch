package com.watchwatcher.app.data.catalog

import kotlinx.coroutines.flow.first
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.settings.SettingsRepository
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Search over the whole bundled database, thousands of watches. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class CatalogSearchTest {

    private lateinit var db: WatchDatabase
    private lateinit var catalog: CatalogRepository
    private val watches: List<CatalogWatchEntity> by lazy {
        Http.json.decodeFromString(CatalogFile.serializer(), File("src/main/assets/catalog/watches.json").readText())
            .watches.map { it.toEntity(CatalogWatchEntity.SOURCE_BUNDLED) }
    }

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).allowMainThreadQueries().build()
        catalog = CatalogRepository(context, db.catalogDao(), Http(OkHttpClient()), SettingsRepository(context))
        db.catalogDao().upsertAll(watches)
    }

    @After
    fun tearDown() = db.close()

    private fun search(q: String, filters: CatalogFilters = CatalogFilters(), limit: Int = 100_000) = runBlocking { catalog.search(q, filters, limit) }

    @Test
    fun `every watch with all the words is found, however many share a word`() {
        for (q in listOf("omega blue", "seiko", "steel black", "tag heuer carrera blue", "hublot titanium", "nomos club")) {
            val tokens = SearchNormalizer.tokens(q)
            val expected = watches.filter { w -> tokens.all(w.searchText::contains) }.map { it.id }.toSet()
            assertTrue("$q matches plenty", expected.size > 10)
            assertEquals(q, expected, search(q).map { it.id }.toSet())
        }
        assertTrue("one word can match more than 400 watches", search("steel").size > 400)
    }

    @Test
    fun `filters narrow the search, and work without words`() {
        val filters = CatalogFilters(brand = "omega", movementType = "automatic", minDiameter = 38.0, maxDiameter = 42.0, material = "gold", feature = "Diver")
        val expected = watches.filter(filters::matches)
        assertTrue(expected.size > 3)
        assertEquals(expected.map { it.id }.toSet(), search("", filters).map { it.id }.toSet())
        for (f in listOf(CatalogFilters(feature = "GMT"), CatalogFilters(maxDiameter = 30.0), CatalogFilters(minDiameter = 46.0), CatalogFilters(material = "Titanium", movementType = "Spring Drive"))) {
            assertEquals("$f", watches.filter(f::matches).map { it.id }.toSet(), search("", f).map { it.id }.toSet())
        }
        val first = search("", CatalogFilters(feature = "GMT"), limit = 20)
        assertEquals(20, first.size)
        assertEquals("by brand and model", first.sortedWith(compareBy({ it.brand }, { it.model })).map { it.id }, first.map { it.id })
        val blue = CatalogFilters(brand = "Tudor", feature = "GMT")
        assertEquals(watches.filter { blue.matches(it) && "black bay" in it.searchText }.map { it.id }.toSet(), search("black bay", blue).map { it.id }.toSet())
    }

    @Test
    fun `featured watches are one per brand, newest first, with pictures`() = runBlocking {
        val featured = catalog.featured(12).first()
        assertEquals(12, featured.size)
        assertEquals(featured.size, featured.map { it.brand }.toSet().size)
        assertTrue(featured.all { !it.imageUrl.isNullOrBlank() })
        val newest = watches.filter { !it.imageUrl.isNullOrBlank() }.groupBy { it.brand }.mapValues { (_, all) -> all.maxOf { it.year ?: 0 } }
        assertEquals("each is its brand's newest", featured.map { newest[it.brand] }, featured.map { it.year ?: 0 })
        assertEquals(newest.values.sortedDescending().take(12), featured.map { it.year ?: 0 })
    }

    @Test
    fun `a short word shows several brands, not one brand's whole range`() = runBlocking {
        val first = search("sub", limit = 60).take(4).map { it.brand }
        assertTrue("$first", "Rolex" in first && "Doxa" in first)
        val suggested = catalog.suggestions("sub").map { it.label }
        assertTrue("$suggested", "Rolex Submariner" in suggested.take(4) && "Doxa SUB" in suggested.take(4))
        assertEquals("a finished word comes first", "Doxa", search("sub 300", limit = 5).first().brand)
        assertEquals(listOf("a1", "b1", "a2", "a3"), CatalogRepository.takingTurns(listOf("a1", "a2", "a3", "b1")) { it.take(1) })
    }

    @Test
    fun `the best match comes first`() {
        assertEquals("126610LN", search("126610-ln", limit = 5).first().reference)
        assertEquals("Omega", search("omega speedmaster", limit = 5).first().brand)
        assertTrue(search("speed master", limit = 40).any { it.brand == "Omega" })
        assertTrue(search("nothing like this at all").isEmpty())
        assertTrue(search("").isEmpty())
        assertEquals("the Alpinists, by the name collectors use", "Seiko", search("alpinist", limit = 5).first().brand)
        assertTrue(search("50% off_").isEmpty())
    }
}
