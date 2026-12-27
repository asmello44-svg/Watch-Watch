package com.watchwatcher.app.data.guides

import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.specs.Manufacturers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GuidesTest {
    private val guides = Http.json.decodeFromString(GuideFile.serializer(), File("src/main/assets/${GuideRepository.ASSET}").readText()).guides

    private fun forWatch(brand: String, model: String) = GuideMatcher.forWatch(guides, brand, model, 5)

    @Test
    fun `every guide is a link to the publisher with a title`() {
        assertTrue("${guides.size} guides", guides.size > 500)
        assertEquals("no guide twice", guides.size, guides.map { it.url }.toSet().size)
        guides.forEach { g ->
            assertTrue(g.url, g.url.startsWith("https://teddybaldassarre.com/"))
            assertTrue(g.url, g.title.isNotBlank() && '&' + "amp;" !in g.title)
            g.imageUrl?.let { assertTrue(it, it.startsWith("https://")) }
        }
        GuideKind.entries.forEach { k -> assertTrue("$k", guides.count { it.kind == k } > 20) }
    }

    @Test
    fun `a watch gets guides about its own model first`() {
        val blackBay = forWatch("Tudor", "Black Bay 58, Burgundy Dial, Three-Link Steel Bracelet")
        assertTrue(blackBay.map { it.title }.toString(), blackBay.first().title.contains("Black Bay"))
        assertTrue(forWatch("Omega", "Speedmaster Moonwatch Professional 42 mm").first().title.contains("Speedmaster"))
        assertTrue(forWatch("Cartier", "Tank Must de Cartier Large, Steel").first().title.contains("Tank"))
        assertTrue(forWatch("TAG Heuer", "Monaco Calibre 11").first().title.contains("Monaco"))
    }

    @Test
    fun `a watch never gets guides about another model or brand`() {
        val datejust = forWatch("Rolex", "Datejust 41, blue dial, Oystersteel")
        assertFalse(datejust.map { it.title }.toString(), datejust.any { it.title.contains("Explorer") || it.title.contains("Submariner Guide") })
        listOf("Rolex" to "Datejust 41", "Seiko" to "5 Sports SKX", "Grand Seiko" to "Heritage SBGA211").forEach { (brand, model) ->
            val found = forWatch(brand, model)
            assertTrue("$brand has guides", found.isNotEmpty())
            found.forEach { g -> assertTrue("${g.title} for $brand", g.brands.contains(brand)) }
        }
        assertTrue(forWatch("No Such Brand", "Submariner").isEmpty())
    }

    @Test
    fun `guides are found by brand, model or topic`() {
        assertTrue(GuideMatcher.search(guides, "water resistance").any { it.kind == GuideKind.LEARN })
        assertTrue(GuideMatcher.search(guides, "Black Bay").size > 3)
        assertEquals(guides, GuideMatcher.search(guides, "  "))
        assertTrue(GuideMatcher.search(guides, "zzzz").isEmpty())
    }

    @Test
    fun `guide brands match the names the watch database uses`() {
        val known = guides.flatMap { it.brands }.toSet().filter { Manufacturers.forBrand(it)?.brand == it }
        assertTrue("$known", known.containsAll(listOf("Rolex", "Omega", "Tudor", "Seiko", "Cartier", "TAG Heuer")))
    }
}
