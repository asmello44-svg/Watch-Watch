package com.watchwatcher.app.data

import com.watchwatcher.app.data.db.ConditionFilter
import com.watchwatcher.app.data.encyclopedia.EncyclopediaRepository
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.price.OfferFilter
import com.watchwatcher.app.data.price.PriceQuery
import com.watchwatcher.app.data.price.PriceSourceContext
import com.watchwatcher.app.data.price.ShopSite
import com.watchwatcher.app.data.price.ShopSiteSource
import com.watchwatcher.app.data.reviews.ReviewRepository
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The real shops, Wikipedia and Google News, replayed from a local server with the answers they gave
 * in the live check: what each returns is real, only the network is local.
 */
class OnlineSourcesTest {

    private lateinit var server: MockWebServer
    private lateinit var http: Http
    private val routes = mutableMapOf<String, (RecordedRequest) -> MockResponse>()

    @Before
    fun setUp() {
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val key = "${request.getHeader("X-Original-Host")}${request.requestUrl!!.encodedPath}"
                    return routes[key]?.invoke(request) ?: MockResponse().setResponseCode(404).setBody("{}")
                }
            }
            start()
        }
        // Every request goes to the local server; the host it was meant for travels in a header.
        http = Http(
            OkHttpClient.Builder().proxy(Proxy.NO_PROXY).addInterceptor { chain ->
                val original = chain.request().url
                val local = original.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(local).header("X-Original-Host", original.host).build())
            }.build(),
        )
    }

    @After
    fun tearDown() = server.shutdown()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun shopProducts(vararg products: String) = json("""{"resources":{"results":{"products":[${products.joinToString(",")}]}}}""")

    private fun query(brand: String, model: String, reference: String) =
        PriceQuery(brand, model, reference, "$brand $reference", ConditionFilter.ANY, "USD")

    private fun context(site: ShopSite) = PriceSourceContext(serpApiKey = "", shopSites = listOf(site), trackedUrls = emptyList(), officialUrl = null)

    @Test
    fun `a shop listing counts when the reference is in its product handle, not its title`() = runBlocking {
        // Henne Jewelers titles its listings just "Black Bay 58 GMT"; the reference is in the handle.
        val searched = mutableListOf<String?>()
        routes["www.hennejewelers.com/search/suggest.json"] = { r ->
            searched += r.requestUrl!!.queryParameter("q")
            shopProducts(
                """{"title":"Black Bay 58 GMT","vendor":"Tudor","handle":"tudorm7939g1a0nru-0001","tags":["Black Bay 58"],"price":"5525.00","compare_at_price_max":"0.00","available":true,"url":"/products/tudorm7939g1a0nru-0001?_pos=1","image":"//cdn.shopify.com/gmt.jpg","variants":[]}""",
                """{"title":"Black Bay 58","vendor":"Tudor","handle":"tudor-m7939a1a0nu-0001","tags":["Black Bay 58"],"price":"5350.00","compare_at_price_max":"0.00","available":true,"url":"/products/tudor-m7939a1a0nu-0001","image":null,"variants":[]}""",
            )
        }
        val q = query("Tudor", "Black Bay 58 GMT", "M7939G1A0NRU-0001")
        val offers = ShopSiteSource(http).search(q, context(ShopSite("Henne Jewelers", "hennejewelers.com", userAdded = false, currency = "USD")))
        val relevant = offers.filter { OfferFilter.isRelevant(it.title, q, it.matchText) }

        assertEquals(listOf("M7939G1A0NRU-0001"), searched)
        assertEquals(1, relevant.size)
        assertEquals("Tudor Black Bay 58 GMT", relevant.single().title)
        assertEquals(5525.0, relevant.single().price, 0.0)
        assertEquals("https://www.hennejewelers.com/products/tudorm7939g1a0nru-0001", relevant.single().url)
        assertFalse("the plain Black Bay 58 is a different watch", OfferFilter.isRelevant("Tudor Black Bay 58", q))
    }

    @Test
    fun `when the reference finds nothing, the shop is searched by model and the reference is matched in its tags`() = runBlocking {
        // Teddy Baldassarre stores Omega's 310.30.42.50.01.002 as the tag "O31030425001002", which its search can't find.
        val searched = mutableListOf<String?>()
        routes["www.teddybaldassarre.com/search/suggest.json"] = { r ->
            val term = r.requestUrl!!.queryParameter("q")
            searched += term
            if (term == "310.30.42.50.01.002") shopProducts()
            else shopProducts(
                """{"title":"Speedmaster Moonwatch Professional Sapphire 42mm","vendor":"OMEGA","handle":"omega-speedmaster-sapphire","tags":["Brand:OMEGA","O31030425001002"],"price":"9000.00","compare_at_price_max":"0.00","available":true,"url":"/products/omega-speedmaster-sapphire","image":null,"variants":[]}""",
                """{"title":"Speedmaster Moonwatch Professional Hesalite 42mm","vendor":"OMEGA","handle":"omega-speedmaster-hesalite","tags":["Brand:OMEGA","O31030425001001"],"price":"7800.00","compare_at_price_max":"0.00","available":true,"url":"/products/omega-speedmaster-hesalite","image":null,"variants":[]}""",
                """{"title":"Speedmaster Moonwatch Professional Chronograph 42mm","vendor":"OMEGA","handle":"omega-speedmaster-white","tags":["O31030425004001"],"price":"9100.00","compare_at_price_max":"0.00","available":false,"url":"/products/omega-speedmaster-white","image":null,"variants":[]}""",
            )
        }
        val q = query("Omega", "Speedmaster Moonwatch Professional", "310.30.42.50.01.002")
        val offers = ShopSiteSource(http).search(q, context(ShopSite("Teddy Baldassarre", "teddybaldassarre.com", userAdded = false, currency = "USD")))
        val relevant = offers.filter { OfferFilter.isRelevant(it.title, q, it.matchText) }

        assertEquals(listOf("310.30.42.50.01.002", "Omega Speedmaster Moonwatch Professional"), searched)
        assertEquals("sold-out listings are skipped", 2, offers.size)
        assertEquals(listOf(9000.0), relevant.map { it.price })
        assertEquals("Omega Speedmaster Moonwatch Professional Sapphire 42mm", relevant.single().title)
    }

    @Test
    fun `a brand whose name means something else on Wikipedia gets its watch article`() = runBlocking {
        val asked = mutableListOf<String>()
        routes["en.wikipedia.org/api/rest_v1/page/summary/Omega"] = {
            asked += "Omega"
            json("""{"type":"standard","title":"Omega","description":"Last letter of the Greek alphabet","extract":"Omega is the twenty-fourth and last letter of the Greek alphabet."}""")
        }
        routes["en.wikipedia.org/api/rest_v1/page/summary/Omega_SA"] = {
            asked += "Omega SA"
            json("""{"type":"standard","title":"Omega SA","description":"Swiss luxury watchmaker","extract":"Omega SA is a Swiss luxury watchmaker based in Biel/Bienne."}""")
        }
        val overview = EncyclopediaRepository(http).overviewFor("Omega", null, "Seamaster Diver 300M")

        assertEquals(listOf("Omega SA"), overview.map { it.title })
        assertEquals(listOf("Omega SA"), asked)
    }

    @Test
    fun `an article that isn't about watches is skipped and the brand is searched as a watchmaker`() = runBlocking {
        // A brand the app has no article for, whose name is also a unit of light.
        routes["en.wikipedia.org/api/rest_v1/page/summary/Lumen"] = {
            json("""{"type":"standard","title":"Lumen","description":"SI unit of luminous flux","extract":"The lumen is the unit of luminous flux."}""")
        }
        routes["en.wikipedia.org/w/rest.php/v1/search/title"] = { r ->
            if (r.requestUrl!!.queryParameter("q") == "Lumen watch") {
                json("""{"pages":[{"title":"Lumen (unit)","description":"SI unit"},{"title":"Lumen Watches","description":"Swiss watchmaker founded in 1920"}]}""")
            } else {
                json("""{"pages":[]}""")
            }
        }
        routes["en.wikipedia.org/api/rest_v1/page/summary/Lumen_Watches"] = {
            json("""{"type":"standard","title":"Lumen Watches","description":"Swiss watchmaker","extract":"Lumen Watches is a Swiss watchmaker founded in 1920."}""")
        }
        val overview = EncyclopediaRepository(http).overviewFor("Lumen", "Diver", "Diver 200")

        assertEquals(listOf("Lumen Watches"), overview.map { it.title })
    }

    @Test
    fun `reviews use one name per publication and leave out the publications' online shops`() = runBlocking {
        routes["news.google.com/rss/search"] = {
            MockResponse().setHeader("Content-Type", "application/rss+xml").setBody(
                """<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"><channel><title>Google News</title>
                <item><title>Hands-on with the Tudor Black Bay Fifty-Eight - Fratello Watches</title><link>https://news.google.com/rss/articles/a</link>
                  <pubDate>Tue, 08 Dec 2026 10:00:00 GMT</pubDate><source url="https://www.fratellowatches.com">Fratello Watches</source></item>
                <item><title>Tudor Black Bay Fifty-Eight 39mm - HODINKEE Shop</title><link>https://news.google.com/rss/articles/b</link>
                  <pubDate>Mon, 07 Dec 2026 10:00:00 GMT</pubDate><source url="https://shop.hodinkee.com">HODINKEE Shop</source></item>
                <item><title>Black Bay Fifty-Eight rubber strap - aBlogtoWatch Store</title><link>https://news.google.com/rss/articles/c</link>
                  <pubDate>Sun, 06 Dec 2026 10:00:00 GMT</pubDate><source url="https://store.ablogtowatch.com">aBlogtoWatch Store</source></item>
                </channel></rss>""",
            )
        }
        val reviews = ReviewRepository(http).reviewsFor("Tudor", "Black Bay Fifty-Eight", "M79030N-0001")

        assertEquals(listOf("Fratello"), reviews.map { it.publication })
        assertTrue(reviews.single().title.startsWith("Hands-on with the Tudor"))
    }
}
