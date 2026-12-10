package com.watchwatch.app.data.catalog

import com.watchwatch.app.data.collection.CollectionRepository
import com.watchwatch.app.data.db.CollectionItemEntity
import com.watchwatch.app.data.db.OwnershipStatus
import com.watchwatch.app.data.db.WearEntity
import com.watchwatch.app.data.specs.Manufacturers
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `search normalization handles accents and reference formats`() {
        assertEquals("a. lange sohne", SearchNormalizer.normalize("A. Lange & Söhne"))
        assertEquals("126610ln", SearchNormalizer.compact("126610-LN"))
        assertEquals(listOf("omega", "311.30.42.30.01.005"), SearchNormalizer.tokens("Omega 311.30.42.30.01.005"))
        assertEquals("a-lange-sohne-lange-1-191-032", CatalogIds.idFor("A. Lange & Söhne", "Lange 1", "191.032"))
    }

    @Test
    fun `bundled catalog is valid and matches the published copy`() {
        val bundled = File("src/main/assets/catalog/watches.json")
        val published = File("../catalog/watches.json")
        val catalog = json.decodeFromString(CatalogFile.serializer(), bundled.readText())
        assertTrue(catalog.watches.size >= 50)
        assertEquals(bundled.readText(), published.readText())

        val ids = catalog.watches.map { it.toEntity("bundled").id }
        assertEquals("duplicate ids: ${ids.groupBy { it }.filter { it.value.size > 1 }.keys}", ids.size, ids.toSet().size)
        catalog.watches.forEach { w ->
            assertTrue("${w.brand} ${w.model} has no reference", w.reference.isNotBlank())
            assertNotNull("No official site known for ${w.brand}", Manufacturers.forBrand(w.brand))
            w.caseDiameterMm?.let { assertTrue("${w.model} diameter $it", it in 20.0..60.0) }
            w.waterResistanceM?.let { assertTrue("${w.model} WR $it", it in 0..12_000) }
        }
    }

    @Test
    fun `collection statistics`() {
        val today = 20_000L
        val items = listOf(
            CollectionItemEntity(id = 1, brand = "Omega", model = "Speedmaster", purchasePrice = 6000.0, estimatedValue = 6500.0),
            CollectionItemEntity(id = 2, brand = "Omega", model = "Seamaster", purchasePrice = 5000.0),
            CollectionItemEntity(id = 3, brand = "Seiko", model = "SPB143", purchasePrice = 1000.0),
            CollectionItemEntity(id = 4, brand = "Rolex", model = "Submariner", status = OwnershipStatus.WISHLIST),
            CollectionItemEntity(id = 5, brand = "Tudor", model = "BB58", status = OwnershipStatus.SOLD, purchasePrice = 3000.0),
        )
        val wears = listOf(
            WearEntity(itemId = 1, day = today), WearEntity(itemId = 1, day = today - 1), WearEntity(itemId = 3, day = today - 2),
            WearEntity(itemId = 3, day = today - 100),
        )
        val s = CollectionRepository.computeStats(items, wears, today)
        assertEquals(3, s.ownedCount)
        assertEquals(1, s.wishlistCount)
        assertEquals(1, s.soldCount)
        assertEquals(12_000.0, s.totalPaid, 0.001)
        assertEquals(12_500.0, s.estimatedValue, 0.001)
        assertEquals("Omega", s.brands.first().brand)
        assertEquals(2, s.brands.first().count)
        assertEquals(1L, s.mostWorn?.first?.id)
        assertEquals(3, s.wearsLast30Days)
        assertEquals(setOf(1L), s.wornToday)
    }
}
