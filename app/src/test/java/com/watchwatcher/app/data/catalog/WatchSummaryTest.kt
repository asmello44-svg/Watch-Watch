package com.watchwatcher.app.data.catalog

import com.watchwatcher.app.data.db.CatalogWatchEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WatchSummaryTest {

    @Test
    fun `a full record reads as a short summary`() {
        val gmt = CatalogWatchEntity(
            id = "tudor-black-bay-58-gmt-m7939g1a0nru-0001",
            brand = "Tudor",
            family = "Black Bay",
            model = "Black Bay 58 GMT",
            reference = "M7939G1A0NRU-0001",
            year = 2024,
            caseDiameterMm = 39.0,
            caseMaterial = "Steel",
            crystal = "Sapphire",
            dialColor = "Black",
            waterResistanceM = 200,
            movement = "MT5450-U",
            movementType = "Automatic",
            bracelet = "Steel three-link bracelet",
            complications = listOf("GMT", "Date"),
        )
        assertEquals(
            "The Tudor Black Bay 58 GMT (M7939G1A0NRU-0001) is a 39 mm steel watch from 2024. " +
                "It runs on the automatic calibre MT5450-U. " +
                "Functions: GMT and date. " +
                "Water resistant to 200 m, with a sapphire crystal and a black dial, on a steel three-link bracelet.",
            WatchSummary.atAGlance(gmt),
        )
    }

    @Test
    fun `names keep their capitals and hand-wound movements are named that way`() {
        val speedmaster = CatalogWatchEntity(
            id = "omega", brand = "Omega", model = "Speedmaster Moonwatch Professional", reference = "310.30.42.50.01.001",
            caseDiameterMm = 42.0, caseMaterial = "Steel", crystal = "Hesalite", movement = "3861", movementType = "Manual",
            powerReserveHours = 50, frequencyVph = 21600, complications = listOf("Chronograph", "Small seconds"),
        )
        val summary = WatchSummary.atAGlance(speedmaster)!!
        assertEquals(
            "The Omega Speedmaster Moonwatch Professional (310.30.42.50.01.001) is a 42 mm steel watch. " +
                "It runs on the hand-wound calibre 3861 with a 50-hour power reserve and beats at 21,600 vibrations per hour. " +
                "Functions: chronograph and small seconds. " +
                "It has a Hesalite crystal.",
            summary,
        )
        val sub = CatalogWatchEntity(id = "rolex", brand = "Rolex", model = "Submariner Date", reference = "126610LN", caseMaterial = "Oystersteel", bracelet = "Oyster", movementType = "Automatic")
        assertEquals(
            "The Rolex Submariner Date (126610LN) is an Oystersteel watch. It runs on an automatic movement. It comes on an Oyster bracelet.",
            WatchSummary.atAGlance(sub),
        )
        val gold = sub.copy(caseMaterial = "18 ct yellow gold", bracelet = null)
        assertEquals("The Rolex Submariner Date (126610LN) is an 18 ct yellow gold watch. It runs on an automatic movement.", WatchSummary.atAGlance(gold))
    }

    @Test
    fun `brands and references are not repeated`() {
        val seiko = CatalogWatchEntity(id = "s", brand = "Seiko", model = "Seiko 5 Sports", reference = "SRPD55", caseDiameterMm = 42.5, caseMaterial = "Steel", movementType = "Automatic", powerReserveHours = 80)
        assertEquals("The Seiko 5 Sports (SRPD55) is a 42.5 mm steel watch. It runs on an automatic movement with an 80-hour power reserve.", WatchSummary.atAGlance(seiko))
        val skx = CatalogWatchEntity(id = "k", brand = "Seiko", model = "SKX007", reference = "SKX007", caseDiameterMm = 42.0, waterResistanceM = 1220, crystal = "Hardlex")
        assertEquals("The Seiko SKX007 is a 42 mm watch. Water resistant to 1,220 m, with a Hardlex crystal.", WatchSummary.atAGlance(skx))
    }

    @Test
    fun `a record with almost nothing in it gets no summary`() {
        assertNull(WatchSummary.atAGlance(CatalogWatchEntity(id = "x", brand = "Sinn", model = "556", reference = "", caseDiameterMm = 38.5)))
    }

    @Test
    fun `database links name no encyclopedia or marketplace`() {
        val names = WatchSummary.databaseLinks("Tudor", "Black Bay 58 GMT", "M7939G1A0NRU-0001").map { it.name }
        assertEquals(listOf("WatchBase", "WatchCharts"), names)
        assertFalse(WatchSummary.databaseLinks("Tudor", "Black Bay", "").any { it.url.contains("wikipedia") })
    }
}
