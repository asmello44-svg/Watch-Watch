package com.watchwatcher.app.data.specs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredDataExtractorTest {

    @Test
    fun `parses prices in US, European and Swiss formats`() {
        assertEquals(1234.5, StructuredDataExtractor.parsePrice("1,234.50")!!, 0.001)
        assertEquals(12345.0, StructuredDataExtractor.parsePrice("12.345,00 €")!!, 0.001)
        assertEquals(8950.0, StructuredDataExtractor.parsePrice("USD 8,950")!!, 0.001)
        assertEquals(12.5, StructuredDataExtractor.parsePrice("12,50")!!, 0.001)
        assertEquals(9900.0, StructuredDataExtractor.parsePrice("$ 9.900")!!, 0.001)
        assertEquals(9.99, StructuredDataExtractor.parsePrice("9.99")!!, 0.001)
        assertEquals(10500.0, StructuredDataExtractor.parsePrice("CHF 10'500.–")!!, 0.001)
        assertEquals(1234567.0, StructuredDataExtractor.parsePrice("1.234.567")!!, 0.001)
        assertEquals(10450.0, StructuredDataExtractor.parsePrice("10450")!!, 0.001)
        assertNull(StructuredDataExtractor.parsePrice(""))
        assertNull(StructuredDataExtractor.parsePrice("Price on request"))
    }

    @Test
    fun `reads JSON-LD product with sale price and additional properties`() {
        val html = """
            <html><head>
            <meta property="og:title" content="OG title">
            <script type="application/ld+json">
            {"@context":"https://schema.org","@graph":[
              {"@type":"BreadcrumbList","itemListElement":[]},
              {"@type":"Product","name":"Seamaster Diver 300M","sku":"210.30.42.20.03.001",
               "brand":{"@type":"Brand","name":"Omega"},
               "image":["/images/smd.jpg"],
               "description":"<p>Co-Axial Master Chronometer</p>",
               "additionalProperty":[
                 {"@type":"PropertyValue","name":"Case diameter","value":"42 mm"},
                 {"@type":"PropertyValue","name":"Water resistance","value":"30 bar (300 metres / 1000 feet)"},
                 {"@type":"PropertyValue","name":"Power reserve","value":"55 hours"},
                 {"@type":"PropertyValue","name":"Movement","value":"Self-winding Co-Axial Master Chronometer 8800"}
               ],
               "offers":{"@type":"Offer","price":"5,900.00","priceCurrency":"USD","availability":"https://schema.org/InStock",
                 "priceSpecification":[{"@type":"UnitPriceSpecification","priceType":"https://schema.org/StrikethroughPrice","price":6900}]}
              }]}
            </script></head><body></body></html>
        """.trimIndent()

        val p = StructuredDataExtractor.extract(html, "https://www.omegawatches.com/watch-omega-seamaster")

        assertEquals("Seamaster Diver 300M", p.name)
        assertEquals("Omega", p.brand)
        assertEquals("210.30.42.20.03.001", p.sku)
        assertEquals("Co-Axial Master Chronometer", p.description)
        assertEquals("https://www.omegawatches.com/images/smd.jpg", p.imageUrl)
        assertEquals(5900.0, p.price!!, 0.001)
        assertEquals(6900.0, p.originalPrice!!, 0.001)
        assertEquals("USD", p.currency)
        assertEquals("InStock", p.availability)
        assertEquals(42.0, p.normalized.caseDiameterMm!!, 0.001)
        assertEquals(300, p.normalized.waterResistanceM)
        assertEquals(55, p.normalized.powerReserveHours)
        assertEquals("Automatic", p.normalized.movementType)
        assertTrue(p.hasUsefulData)
    }

    @Test
    fun `falls back to OpenGraph tags and spec tables`() {
        val html = """
            <html><head>
              <title>Page</title>
              <meta property="og:title" content="Black Bay 58">
              <meta property="og:image" content="//cdn.example.com/bb58.png">
              <meta property="product:price:amount" content="4,150.00">
              <meta property="product:price:currency" content="USD">
            </head><body>
              <table>
                <tr><th>Case size</th><td>39 mm</td></tr>
                <tr><th>Lug width</th><td>20 mm</td></tr>
                <tr><th>Frequency</th><td>4 Hz (28,800 vph)</td></tr>
              </table>
              <dl><dt>Crystal</dt><dd>Domed sapphire</dd></dl>
              <ul class="specs-list"><li><span class="label">Dial</span><span class="value">Black, gilt</span></li></ul>
            </body></html>
        """.trimIndent()

        val p = StructuredDataExtractor.extract(html, "https://www.tudorwatch.com/en/watch/m79030n-0001")

        assertEquals("Black Bay 58", p.name)
        assertEquals("https://cdn.example.com/bb58.png", p.imageUrl)
        assertEquals(4150.0, p.price!!, 0.001)
        assertEquals("USD", p.currency)
        assertEquals("39 mm", p.specs["Case size"])
        assertEquals(39.0, p.normalized.caseDiameterMm!!, 0.001)
        assertEquals(20, p.normalized.lugWidthMm)
        assertEquals(28800, p.normalized.frequencyVph)
        assertEquals("Domed sapphire", p.normalized.crystal)
        assertEquals("Black, gilt", p.specs["Dial"])
    }

    @Test
    fun `pages without product data are not useful`() {
        val p = StructuredDataExtractor.extract("<html><body><p>Hello</p></body></html>", "https://example.com")
        assertNull(p.price)
        assertTrue(p.specs.isEmpty())
    }
}
