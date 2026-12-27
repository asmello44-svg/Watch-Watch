package com.watchwatcher.app.data.preowned

import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.price.Condition
import com.watchwatcher.app.ui.prices.PreOwnedChoices
import com.watchwatcher.app.ui.prices.PreOwnedSort
import com.watchwatcher.app.ui.prices.PreOwnedViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PreOwnedTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var server: MockWebServer
    private var clock = 1_800_000_000_000
    private var downFrom = Int.MAX_VALUE
    private var pages = listOf(first)

    @Before
    fun setUp() {
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val page = request.requestUrl!!.queryParameter("page")!!.toInt()
                    if (page >= downFrom) return MockResponse().setResponseCode(503)
                    return MockResponse().setHeader("Set-Cookie", "cart_currency=USD; path=/")
                        .setBody("""{"products":[${pages.getOrNull(page - 1)?.joinToString(",").orEmpty()}]}""")
                }
            }
            start()
        }
    }

    @After fun tearDown() = server.shutdown()

    private fun store() = PreOwnedStore(Http(OkHttpClient()), File(folder.root, "stock/list.json"), server.url("").toString().trimEnd('/'), { clock }, pauseMs = 0)

    @Test
    fun `the stock is read with prices, markdowns and references, newest first`() = runBlocking {
        val stock = store().latest()
        assertEquals("USD", stock.currency)
        assertEquals(listOf("1815 Rattrapante", "Aquanaut", "Speedmaster 'Ed White'"), stock.watches.map { it.name })
        val (lange, patek, omega) = stock.watches
        assertEquals("A. Lange & Söhne", lange.brand)
        assertEquals("5167A-001", patek.reference)
        assertEquals(89500.0, patek.price, 0.0)
        assertNull("the same price isn't a markdown", patek.discountPercent)
        assertEquals(20, omega.discountPercent)
        assertTrue(omega.vintage)
        assertEquals("https://cdn.shopify.com/ed.jpg", omega.imageUrl)
        assertTrue(omega.url.endsWith("/products/omega-ed-white"))
    }

    @Test
    fun `the list is kept for hours and asked for again when it's old or refreshed`() = runBlocking {
        val s = store()
        s.latest()
        assertEquals(1, server.requestCount)
        clock += 60 * 60 * 1000
        assertEquals(3, store().latest().watches.size)
        assertEquals("still fresh, also for a new start of the app", 1, server.requestCount)
        s.latest(force = true)
        assertEquals(2, server.requestCount)
        s.latest(force = true)
        assertEquals("a second pull right away doesn't ask again", 2, server.requestCount)
        clock += 7 * 60 * 60 * 1000
        s.latest()
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `a page that fails keeps the saved stock instead of half a list`() = runBlocking {
        pages = listOf(first)
        val s = store()
        s.latest()
        clock += 24 * 60 * 60 * 1000
        pages = listOf(List(250) { product(1000L + it, "Watch $it", "Rolex", "9000.00") }, first)
        downFrom = 2
        try {
            s.latest()
            fail("a missing page should be reported")
        } catch (_: java.io.IOException) {
        }
        assertEquals(3, s.saved().watches.size)
        downFrom = Int.MAX_VALUE
        assertEquals("every page counts", 253, s.latest().watches.size)
    }

    @Test
    fun `only a reference the description gives this watch is used`() {
        fun ref(text: String) = StatedReference.find("<p>$text</p>")
        assertEquals("310.30.42.50.01.001", ref("This Omega is a Reference 310.30.42.50.01.001, in steel."))
        assertEquals("5167A-001", ref("Launched in 1997 as Reference 5060A, the Aquanaut grew up. This particular example is a Reference 5167A-001, complete with box."))
        // The full number, when the short one comes first.
        assertEquals("5396R-011", ref("The Reference 5396 is a classic. This example, a 5396, is the Reference 5396R-011."))
        assertEquals("M79470-0004", ref("Nodding to the Rolex Reference 1655. Here we have a Reference&nbsp;M79470-0004 in lovely shape."))
        // History, or several watches and no telling which: no answer rather than a wrong one.
        assertNull(ref("Designed as a tribute to the Reference CK2998, it was an instant hit."))
        assertNull(ref("The Reference 5035 was followed by the Reference 5146."))
        assertNull(ref("A handsome dress watch from the 1960s."))
        assertNull(StatedReference.find(null))
    }

    @Test
    fun `watches on the Wanted list are recognised in the stock`() {
        fun stock(brand: String, name: String, reference: String = "") = PreOwnedWatch(1, brand, name, 1.0, url = "u", reference = reference)
        assertTrue(PreOwnedStore.isSameWatch(stock("Tudor", "Black Bay Pro 'Opaline Dial'", "M79470-0004"), "Tudor", "Black Bay Pro", "79470"))
        assertTrue(PreOwnedStore.isSameWatch(stock("Tudor", "Black Bay Pro", "M79470-0004"), "Tudor", "Black Bay Pro", "M79470-0004"))
        assertTrue(PreOwnedStore.isSameWatch(stock("Patek Philippe", "Annual Calendar", "5035"), "Patek Philippe", "Annual Calendar", "5035G-001"))
        assertTrue("no reference given: the name decides", PreOwnedStore.isSameWatch(stock("Omega", "Seamaster Planet Ocean 600M"), "Omega", "Seamaster Planet Ocean", "215.30"))
        assertFalse(PreOwnedStore.isSameWatch(stock("Omega", "Seamaster Planet Ocean", "111.11"), "Omega", "Seamaster Planet Ocean", "222.22"))
        assertFalse(PreOwnedStore.isSameWatch(stock("Tudor", "Submariner"), "Rolex", "Submariner", ""))
    }

    @Test
    fun `the storefront's choices narrow and order the stock`() = runBlocking {
        val all = store().latest().watches
        fun shown(ch: PreOwnedChoices, wanted: Set<Long> = emptySet()) = PreOwnedViewModel.choose(all, ch, wanted).map { it.brand }
        assertEquals(listOf("A. Lange & Söhne", "Patek Philippe", "Omega"), shown(PreOwnedChoices()))
        assertEquals(listOf("Omega"), shown(PreOwnedChoices(sort = PreOwnedSort.SALE)))
        assertEquals(listOf("Omega", "Patek Philippe", "A. Lange & Söhne"), shown(PreOwnedChoices(sort = PreOwnedSort.LOW)))
        assertEquals(listOf("Omega"), shown(PreOwnedChoices(vintage = true)))
        assertEquals(listOf("Patek Philippe"), shown(PreOwnedChoices(query = "5167a001")))
        assertEquals(listOf("A. Lange & Söhne"), shown(PreOwnedChoices(query = "lange rattrapante")))
        assertEquals(listOf("Patek Philippe"), shown(PreOwnedChoices(wanted = true), setOf(2L)))
        assertTrue(shown(PreOwnedChoices(brand = "Rolex")).isEmpty())
    }

    @Test
    fun `conditions shops use for pre-owned watches`() {
        listOf("Pre-owned", "Preowned", "Used", "Refurbished", "Certified Pre-Owned", "second hand").forEach { assertTrue(it, Condition.isPreOwned(it)) }
        listOf("New", "new", null, "Unworn").forEach { assertFalse("$it", Condition.isPreOwned(it)) }
    }

    private companion object {
        fun product(id: Long, title: String, vendor: String, price: String, was: String? = null, handle: String = "w$id", tags: String = "", body: String = "", type: String = "Watch", available: Boolean = true, at: String = "2026-12-01T10:00:00-05:00", image: String = "https://cdn.shopify.com/$id.jpg") =
            """{"id":$id,"title":"$title","handle":"$handle","vendor":"$vendor","product_type":"$type","published_at":"$at","body_html":"$body","tags":[$tags],
               "variants":[{"id":1,"price":"$price","compare_at_price":${was?.let { "\"$it\"" }},"available":$available}],"images":[{"src":"$image"}]}"""

        val first = listOf(
            product(1, "Speedmaster 'Ed White'", "Omega", "8000.00", was = "10000.00", handle = "omega-ed-white", tags = "\"Vintage\",\"specialpricing\"", image = "https://cdn.shopify.com/ed.jpg", at = "2026-11-01T10:00:00-05:00"),
            product(2, "Patek Philippe Aquanaut", "Patek Philippe", "89500.00", was = "89500.00", body = "<p>This particular example is a Reference 5167A-001.</p>", at = "2026-12-02T10:00:00-05:00"),
            product(3, "A.Lange & Söhne 1815 Rattrapante", "A. Lange & Sohne", "205000.00", at = "2026-12-03T10:00:00-05:00"),
            product(4, "Speedmaster 'Hodinkee' Edition", "Omega", "9000.00"),
            product(5, "Sold Watch", "Rolex", "9000.00", available = false),
            product(6, "Leather strap", "Analog:Shift", "150.00", type = "Strap"),
        )
    }
}
