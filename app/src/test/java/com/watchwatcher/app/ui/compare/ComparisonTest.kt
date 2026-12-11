package com.watchwatcher.app.ui.compare

import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ComparisonTest {
    private val sub = CatalogWatchEntity(
        id = "rolex-sub", brand = "Rolex", model = "Submariner Date", reference = "126610LN", caseDiameterMm = 41.0,
        waterResistanceM = 300, powerReserveHours = 70, movement = "Calibre 3235", msrp = 10_250.0, msrpCurrency = "USD",
    )
    private val bb58 = CatalogWatchEntity(
        id = "tudor-bb58", brand = "Tudor", model = "Black Bay 58", reference = "M7939A1A0NU-0001", caseDiameterMm = 39.0,
        waterResistanceM = 200, powerReserveHours = 70, movement = "MT5400", msrp = 4_400.0, msrpCurrency = "USD", lugWidthMm = 20,
    )

    private fun rows(a: CompareWatch, b: CompareWatch) = Comparison.rows(a, b, "USD").associateBy { it.label }

    @Test
    fun `more water resistance and a lower price are marked, ties are not`() {
        val r = rows(CompareWatch.of(null, sub)!!, CompareWatch.of(null, bb58)!!)
        assertEquals(0, r.getValue("Water resistance").better)
        assertEquals("300 m (30 bar)", r.getValue("Water resistance").left)
        assertNull("70 h each", r.getValue("Power reserve").better)
        assertEquals(1, r.getValue("Retail price").better)
        assertEquals("$4,400", r.getValue("Retail price").right)
        assertNull(r.getValue("Case diameter").better)
        assertEquals(null to "20 mm", r.getValue("Lug width").left to r.getValue("Lug width").right)
        assertFalse("rows nobody has are left out", "Frequency" in r)
    }

    @Test
    fun `best prices count only in the same currency`() {
        val a = CompareWatch.of(null, sub)!!.copy(bestPrice = 9_900.0, bestPriceCurrency = "USD", bestPriceSeller = "Henne Jewelers")
        val b = CompareWatch.of(null, bb58)!!.copy(bestPrice = 4_000.0, bestPriceCurrency = "EUR")
        val r = rows(a, b)
        assertEquals("$9,900 at Henne Jewelers", r.getValue("Best price now").left)
        assertNull(r.getValue("Best price now").better)
        assertEquals(1, rows(a, b.copy(bestPriceCurrency = "USD")).getValue("Best price now").better)
    }

    @Test
    fun `a watch of yours uses your photo and its database specs`() {
        val item = CollectionItemEntity(id = 4, catalogId = "tudor-bb58", brand = "Tudor", model = "Black Bay 58", reference = "M7939A1A0NU-0001", imageUri = "content://mine")
        val w = CompareWatch.of(item, bb58)!!
        assertEquals("item:4", w.key)
        assertEquals("content://mine", w.imageUrl)
        assertEquals(200, w.specs?.waterResistanceM)
        assertEquals("catalog:rolex-sub", CompareWatch.of(null, sub)!!.key)
    }
}
