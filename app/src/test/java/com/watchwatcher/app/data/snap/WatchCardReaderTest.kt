package com.watchwatcher.app.data.snap

import com.watchwatcher.app.data.catalog.CatalogFile
import com.watchwatcher.app.data.catalog.CatalogIds
import com.watchwatcher.app.data.net.Http
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Card text as a camera reads it, against the app's real watch database. */
class WatchCardReaderTest {
    private fun read(text: String, monthFirst: Boolean = true) =
        WatchCardReader(known, monthFirst) { LocalDate.of(2026, 12, 27) }.read(text.trimIndent().lines())

    @Test
    fun `a Rolex card gives the watch, serial, date and dealer`() {
        val card = read(
            """
            ROLEX
            INTERNATIONAL GUARANTEE
            M126610LN-0001
            7K2J81X4
            HENNE JEWELERS
            PITTSBURGH PA
            14 MAR 2024
            """,
        )
        assertEquals("Rolex", card.brand)
        assertEquals("126610LN", card.reference)
        assertEquals("Submariner Date", card.matches.single().model)
        assertEquals("7K2J81X4", card.serial)
        assertEquals(LocalDate.of(2024, 3, 14), card.date)
        assertEquals("Henne Jewelers", card.dealer)
        assertTrue(card.isPapers)
        assertFalse(card.isReceipt)
    }

    @Test
    fun `an Omega card's labels and values are paired, on one row or two`() {
        val card = read(
            """
            OMEGA
            INTERNATIONAL WARRANTY
            Reference   310.30. 42.50.01.001
            Serial No.   88123456
            Date of purchase
            05/11/2023
            Official retailer:
            Example & Sons Jewellers
            """,
        )
        assertEquals("310.30.42.50.01.001", card.reference)
        assertEquals("Speedmaster Moonwatch Professional", card.matches.single().model)
        assertEquals("88123456", card.serial)
        assertEquals(LocalDate.of(2023, 5, 11), card.date)
        assertEquals("Example & Sons Jewellers", card.dealer)
    }

    @Test
    fun `day and month follow the country, unless only one reading is possible`() {
        assertEquals(LocalDate.of(2023, 5, 11), read("Date 05/11/2023", monthFirst = true).date)
        assertEquals(LocalDate.of(2023, 11, 5), read("Date 05/11/2023", monthFirst = false).date)
        assertEquals(LocalDate.of(2023, 11, 5), read("Datum 05.11.2023", monthFirst = true).date)
        assertEquals(LocalDate.of(2024, 4, 13), read("13/04/2024", monthFirst = true).date)
        assertEquals(LocalDate.of(2024, 4, 13), read("04/13/24", monthFirst = false).date)
        assertEquals(LocalDate.of(2024, 4, 13), read("2024-04-13").date)
        assertEquals(LocalDate.of(2024, 4, 13), read("April 13th, 2024").date)
        assertNull("in the future", read("Valid until 13/04/2029").date)
        assertNull("not a day", read("31/02/2024").date)
        assertNull("a reference", read("OMEGA 310.30.42.50.01.001").date)
    }

    @Test
    fun `the date of purchase wins over other dates on the card`() {
        assertEquals(LocalDate.of(2024, 6, 2), read("Printed 01/01/2020\nTUDOR\nDate of sale 06/02/2024").date)
    }

    @Test
    fun `a card without the dial or strap number offers every watch it could be`() {
        val card = read("PATEK PHILIPPE\nCertificate of Origin\nRef. 5167A\nMovement No. 5 123 456\nCase No. 6123456")
        assertEquals("Patek Philippe", card.brand)
        assertTrue(card.matches.isNotEmpty() && card.matches.all { it.reference.startsWith("5167A") })
        assertEquals("6123456", card.serial)
    }

    @Test
    fun `letters and digits the camera mixes up are matched all the same`() {
        assertEquals("126610LN", read("ROLEX\nl266I0LN").reference)
        assertEquals("SBGA211", read("Grand Seiko\nSBGA2ll").reference)
        assertEquals("310.30.42.50.01.001", read("OMEGA\n31O.3O.42.5O.O1.OO1").reference)
    }

    @Test
    fun `a receipt is told apart and its amounts are not taken for a reference`() {
        val card = read(
            """
            LOUIS ANTHONY JEWELERS
            SALES RECEIPT
            07/09/2025
            TUDOR BLACK BAY FIFTY-EIGHT   M79030N-0001
            Subtotal   $4,300.00
            Sales tax   $301.00
            TOTAL   $4,601.00
            """,
        )
        assertEquals("Tudor", card.brand)
        assertEquals("M79030N-0001", card.reference)
        assertEquals("Louis Anthony Jewelers", card.dealer)
        assertTrue(card.isReceipt)
        assertFalse(card.isPapers)
        assertEquals("", card.serial)
    }

    @Test
    fun `numbers that only happen to look like a reference are left out`() {
        val street = read("5035 Main Street\nSuite 1240\nTel. 412 555 0142")
        assertEquals("", street.reference)
        assertEquals("", street.brand)
        assertTrue(street.matches.isEmpty())
        assertTrue(read("").isEmpty)
        assertTrue(read("a photo of nothing in particular").isEmpty)
    }

    @Test
    fun `a watch the database doesn't have still gives its brand, reference and serial`() {
        val card = read("LONGINES\nModel no.: L9.999.4.00.0\nS/N: 55123456")
        assertEquals("Longines", card.brand)
        assertEquals("L9.999.4.00.0", card.reference)
        assertEquals("55123456", card.serial)
        assertTrue(card.matches.isEmpty())
    }

    @Test
    fun `what sits side by side on the card is read as one row`() {
        val lines = listOf(
            TextLine("88123456", 300, 102, 420, 122),
            TextLine("Serial No.", 20, 100, 140, 120),
            TextLine("OMEGA", 100, 20, 300, 60),
            TextLine("Date", 20, 140, 80, 160),
            TextLine("02.05.2024", 300, 143, 420, 163),
        )
        assertEquals(listOf("OMEGA", "Serial No.   88123456", "Date   02.05.2024"), rows(lines))
    }

    @Test
    fun `every reference in the database is recognised from its own text`() {
        val reader = WatchCardReader(known, monthFirst = true) { LocalDate.of(2026, 12, 27) }
        val missed = known.filter { k -> k.reference.count(Char::isLetterOrDigit) >= 4 && k.reference.any(Char::isDigit) }
            .filter { k -> reader.read(listOf(k.brand, "Reference ${k.reference}")).matches.none { it.id == k.id } }
        assertTrue("${missed.size} missed, such as ${missed.take(12).map { it.brand + " " + it.reference }}", missed.isEmpty())
    }

    private companion object {
        val known: List<KnownReference> by lazy {
            Http.json.decodeFromString(CatalogFile.serializer(), File("src/main/assets/catalog/watches.json").readText()).watches
                .filter { it.reference.isNotBlank() }
                .map { KnownReference(CatalogIds.idFor(it.brand, it.model, it.reference), it.brand, it.model, it.reference) }
        }
    }
}
