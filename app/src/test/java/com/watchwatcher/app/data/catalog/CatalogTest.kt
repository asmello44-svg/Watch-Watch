package com.watchwatcher.app.data.catalog

import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.collection.CollectionRepository
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.WearEntity
import com.watchwatcher.app.data.specs.Manufacturers
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `quick normalization of plain text matches the full one`() {
        // Every brand, model and reference in the catalog, plus random plain text with spaces,
        // tabs, punctuation and control characters, must come out exactly as the regex path makes it.
        val catalog = json.decodeFromString(CatalogFile.serializer(), File("src/main/assets/catalog/watches.json").readText())
        val samples = catalog.watches.flatMap { listOfNotNull(it.brand, it.model, it.reference, it.family, it.movement, "${it.brand} ${it.model} ${it.reference}") } +
            Shops.all.flatMap { listOf(it.name) + it.aliases + it.domains } +
            listOf("", " ", "  Rolex  ", "&", "A & B", "\tTAB\tand\nnew line", "--x--", "...", "a\u0001b", "Ref. 126610LN / 2024", "x\u007Fy")
        val random = java.util.Random(7)
        val alphabet = (0 until 128).map { it.toChar() }
        val randomText = List(5_000) { String(CharArray(random.nextInt(24)) { alphabet[random.nextInt(alphabet.size)] }) }
        for (text in samples + randomText) {
            assertEquals("normalize(\"$text\")", SearchNormalizer.normalizeAny(text), SearchNormalizer.normalize(text))
            assertEquals(
                "compact(\"$text\")",
                SearchNormalizer.normalizeAny(text).replace(Regex("[^a-z0-9]"), ""),
                SearchNormalizer.compact(text),
            )
        }
    }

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
        // Without a reference, the name is all that tells two watches apart.
        val unreferenced = catalog.watches.filter { it.reference.isBlank() }.map { "${it.brand} ${it.model}" }
        assertEquals("duplicate names: ${unreferenced.groupBy { it }.filter { it.value.size > 1 }.keys}", unreferenced.size, unreferenced.toSet().size)
        catalog.watches.forEach { w ->
            // Microbrands that sell direct and small independent makers don't all publish reference numbers; everyone else does.
            if (Shops.brandStore(w.brand) == null && w.brand !in NO_PUBLISHED_REFERENCES) assertTrue("${w.brand} ${w.model} has no reference", w.reference.isNotBlank())
            w.imageUrl?.let { assertTrue("${w.model} picture $it", it.startsWith("https://")) }
            assertNotNull("No official site known for ${w.brand}", Manufacturers.forBrand(w.brand))
            // Small ladies' watches such as Cartier's Tank Américaine Mini are about 15 mm across.
            w.caseDiameterMm?.let { assertTrue("${w.model} diameter $it", it in 14.0..60.0) }
            w.waterResistanceM?.let { assertTrue("${w.model} WR $it", it in 0..12_000) }
        }
    }

    @Test
    fun `the catalog covers Grand Seiko and the microbrands, with pictures from the brands`() {
        val catalog = json.decodeFromString(CatalogFile.serializer(), File("src/main/assets/catalog/watches.json").readText())
        assertTrue(catalog.version >= 3)
        val byBrand = catalog.watches.groupBy { it.brand }
        assertTrue("Grand Seiko lineup", byBrand.getValue("Grand Seiko").size >= 100)
        listOf("Trafford Watch Co.", "Wren", "Studio Underd0g", "Monta", "Kuoe Kyoto", "Kiwame Tokyo", "Oak & Oscar").forEach { brand ->
            val watches = byBrand[brand].orEmpty()
            assertTrue("$brand has watches", watches.size >= 10)
            assertTrue("$brand watches all have pictures", watches.all { !it.imageUrl.isNullOrBlank() })
            assertNotNull("$brand sells from its own store", Shops.brandStore(brand))
            assertEquals(brand, Manufacturers.forBrand(brand)?.brand)
        }
        assertTrue(byBrand.getValue("Grand Seiko").count { it.imageUrl?.contains("grand-seiko.com") == true } >= 100)
        assertTrue("NOMOS lineup", byBrand.getValue("NOMOS Glashütte").size >= 150)
        listOf("Baltic", "Lorier", "Halios", "Farer", "Brew", "Zelos", "Serica", "Vaer", "anOrdain", "Unimatic", "Nodus", "Furlan Marri").forEach { brand ->
            assertTrue("$brand has watches", byBrand[brand].orEmpty().size >= 4)
            assertEquals(brand, Manufacturers.forBrand(brand)?.brand)
            assertNotNull("$brand sells from its own store", Shops.brandStore(brand))
        }
        assertTrue("most watches have a picture", catalog.watches.count { !it.imageUrl.isNullOrBlank() } * 10 >= catalog.watches.size * 9)
    }

    @Test
    fun `the catalog covers the newer microbrands and independents`() {
        val catalog = json.decodeFromString(CatalogFile.serializer(), File("src/main/assets/catalog/watches.json").readText())
        assertTrue(catalog.version >= 4)
        val byBrand = catalog.watches.groupBy { it.brand }
        listOf("Beaubleu", "Cincinnati Watch Company", "Dennison", "DuFrane", "echo/neutra", "Hegid", "Traska", "Isotope").forEach { brand ->
            val watches = byBrand[brand].orEmpty()
            assertTrue("$brand has watches", watches.size >= 9)
            assertTrue("$brand watches all have pictures", watches.all { !it.imageUrl.isNullOrBlank() })
            assertNotNull("$brand sells from its own store", Shops.brandStore(brand))
            assertEquals(brand, Manufacturers.forBrand(brand)?.brand)
        }
        listOf("Albishorn", "Naoya Hida", "Berneron", "Fleming", "J.N. Shapiro", "F.P. Journe").forEach { brand ->
            assertTrue("$brand has watches", byBrand[brand].orEmpty().size >= 2)
            assertEquals(brand, Manufacturers.forBrand(brand)?.brand)
            assertTrue("$brand links to its own site", byBrand.getValue(brand).all { w ->
                w.manufacturerUrl?.let { Manufacturers.forUrl(it)?.brand } == brand
            })
        }
        assertTrue("F.P. Journe lineup", byBrand.getValue("F.P. Journe").size >= 20)
        assertTrue("Serica topped up", byBrand.getValue("Serica").size >= 20)
        // Hegid sells the movement "capsule" on its own; only complete watches belong in the database.
        assertTrue(byBrand.getValue("Hegid").none { it.manufacturerUrl.orEmpty().contains("/capsule-") })
    }

    @Test
    fun `the Omega collection has prices, photos and Omega's own references`() {
        val catalog = json.decodeFromString(CatalogFile.serializer(), File("src/main/assets/catalog/watches.json").readText())
        assertTrue(catalog.version >= 11)
        val omega = catalog.watches.filter { it.brand == "Omega" }
        assertTrue("Omega lineup", omega.size >= 300)
        // Two discontinued references from before the dealer's collection have no current photo.
        assertTrue("Omega watches have pictures", omega.count { it.imageUrl.isNullOrBlank() } <= 2)
        assertTrue("almost all have a US price", omega.count { it.msrp != null && it.msrpCurrency == "USD" } >= omega.size - 5)
        assertEquals("one entry per reference", omega.size, omega.map { it.reference }.toSet().size)
        omega.forEach { w -> assertTrue("${w.model}: ${w.reference}", w.reference.orEmpty().matches(Regex("""\d{3}\.\d{2}\.\d{2}\.\d{2}\.\d{2}\.\d{3}"""))) }
        assertEquals(setOf("Speedmaster", "Seamaster", "Constellation", "De Ville"), omega.mapNotNull { it.family }.toSet())
        // Every Speedmaster is a chronograph, and divers are rated as named.
        assertTrue(omega.filter { it.model.startsWith("Speedmaster") }.all { "Chronograph" in it.complications })
        assertTrue(omega.filter { "Diver 300M" in it.model }.all { it.waterResistanceM == 300 })
        assertEquals(omega.size, omega.map { it.model }.toSet().size)
    }

    @Test
    fun `nicknames point at watches in the bundled catalog`() {
        val catalog = json.decodeFromString(CatalogFile.serializer(), File("src/main/assets/catalog/watches.json").readText())
        val refs = catalog.watches.map { SearchNormalizer.compact(it.reference) }.toSet()
        WatchNicknames.all.forEach { nick ->
            val refsForNick = WatchNicknames.referencesFor(nick)
            assertTrue("$nick has references", refsForNick.isNotEmpty())
            refsForNick.forEach { assertTrue("$nick → $it is not in the catalog", it in refs) }
        }
        val pepsi = WatchNicknames.find("Rolex Pepsi")
        assertNotNull(pepsi)
        assertEquals(setOf("126710blro"), pepsi!!.references)
        assertEquals("rolex", pepsi.rest)
        assertEquals("white birch", WatchNicknames.find("grand seiko white birch")?.nickname)
        assertNull(WatchNicknames.find("pepsico"))
    }

    @Test
    fun `search filters`() {
        val sub = CatalogWatchDto(
            brand = "Rolex", model = "Submariner Date", reference = "126610LN", caseDiameterMm = 41.0, caseMaterial = "Oystersteel",
            waterResistanceM = 300, movementType = "Automatic", complications = listOf("Date"),
        ).toEntity("bundled")
        assertTrue(CatalogFilters(material = "Steel", feature = "Diver", minDiameter = SizeRange.LARGE.min, maxDiameter = SizeRange.LARGE.max).matches(sub))
        assertTrue(CatalogFilters(brand = "rolex", movementType = "Automatic", feature = "Date").matches(sub))
        assertFalse(CatalogFilters(feature = "Chronograph").matches(sub))
        assertFalse(CatalogFilters(material = "Gold").matches(sub))
        assertFalse(CatalogFilters(minDiameter = SizeRange.SMALL.min, maxDiameter = SizeRange.SMALL.max).matches(sub))
        assertTrue(sub.searchText.contains("date"))
    }

    @Test
    fun `brand detection for manufacturer site search`() {
        assertEquals("Omega", Manufacturers.detect("omega speedmaster")?.brand)
        assertEquals("Grand Seiko", Manufacturers.detect("Grand Seiko snowflake")?.brand)
        assertEquals("TAG Heuer", Manufacturers.detect("heuer monaco")?.brand)
        assertNull(Manufacturers.detect("speedmaster"))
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

    @Test
    fun `Shinola's watches come with a reference, a price, specs and a photo, and its store is checked for new ones`() {
        val catalog = json.decodeFromString(CatalogFile.serializer(), File("src/main/assets/catalog/watches.json").readText())
        val shinola = catalog.watches.filter { it.brand == "Shinola" }
        assertTrue("Shinola lineup", shinola.size >= 150)
        shinola.forEach { w ->
            assertTrue(w.model, w.reference.orEmpty().startsWith("S0"))
            assertTrue(w.model, w.msrp != null && w.msrpCurrency == "USD")
            assertTrue(w.model, w.caseDiameterMm != null && w.waterResistanceM != null && w.movementType != null)
            assertTrue(w.model, w.imageUrl.orEmpty().startsWith("https://cdn.shopify.com/"))
            assertTrue(w.model, w.manufacturerUrl.orEmpty().startsWith("https://www.shinola.com/products/"))
        }
        assertTrue("no clocks, straps or jewelry", shinola.none { Regex("(?i)clock|necklace|\\bring\\b|travel case").containsMatchIn(it.model) })
        assertEquals("Shinola", Manufacturers.detect("shinola runwell")?.brand)
        assertTrue(NewReleaseFinder.brandStores().any { it.brand == "Shinola" && it.baseUrl == "https://www.shinola.com" })
    }

    private companion object {
        /** Independents that name their watches but publish no reference numbers. */
        val NO_PUBLISHED_REFERENCES = setOf("Naoya Hida", "Berneron", "Fleming", "J.N. Shapiro")
    }
}
