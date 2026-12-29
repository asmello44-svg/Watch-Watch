package com.watchwatcher.app.data

import com.watchwatcher.app.data.db.ConditionFilter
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
 * The real shops and Google News, replayed from a local server with the answers they gave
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
    fun `louis anthony lists rolex under vendor names like rolexv7 and RolexCPO`() = runBlocking {
        // Its titles are just "Submariner Date": the brand comes from the vendor, the reference from the handle.
        val searched = mutableListOf<String?>()
        routes["www.louisanthony.com/search/suggest.json"] = { r ->
            val term = r.requestUrl!!.queryParameter("q")
            searched += term
            if (term == "126610LN") shopProducts()
            else shopProducts(
                """{"title":"Submariner Date","vendor":"rolexv7","type":"","handle":"rolex-submariner-m126610ln-0001","tags":[],"price":"11350.00","compare_at_price_max":"0.00","available":true,"url":"/products/rolex-submariner-m126610ln-0001?_pos=4","image":null,"variants":[]}""",
                """{"title":"Submariner Date","vendor":"rolexv7","type":"","handle":"rolex-submariner-m126610lv-0002","tags":[],"price":"11900.00","compare_at_price_max":"0.00","available":true,"url":"/products/rolex-submariner-m126610lv-0002","image":null,"variants":[]}""",
                """{"title":"Submariner Date","vendor":"RolexCPO","type":"","handle":"rolex-certified-pre-owned-submariner-126610ln-g640814","tags":[],"price":"18950.00","compare_at_price_max":"0.00","available":true,"url":"/products/rolex-certified-pre-owned-submariner-126610ln-g640814","image":null,"variants":[]}""",
            )
        }
        val q = query("Rolex", "Submariner Date", "126610LN")
        val offers = ShopSiteSource(http).search(q, context(ShopSite("Louis Anthony Jewelers", "louisanthony.com", userAdded = false, currency = "USD")))
        val relevant = offers.filter { OfferFilter.isRelevant(it.title, q, it.matchText) }

        assertEquals(listOf("126610LN", "Rolex Submariner Date"), searched)
        assertEquals(listOf(11350.0, 18950.0), relevant.map { it.price })
        assertEquals("Rolex Submariner Date", relevant.first().title)
        assertEquals(null, relevant.first().condition)
        assertEquals("certified pre-owned is labelled", "Pre-owned", relevant.last().condition)
    }

    @Test
    fun `watches of switzerland lists cartier with the reference only in the handle`() = runBlocking {
        val searched = mutableListOf<String?>()
        routes["www.watchesofswitzerland.com/search/suggest.json"] = { r ->
            val term = r.requestUrl!!.queryParameter("q")
            searched += term
            if (term == "WSSA0029") shopProducts()
            else shopProducts(
                """{"title":"Santos de Cartier Medium Model | 35mm, Steel, Silver Dial","vendor":"Cartier","type":"Watches","handle":"cartier-santos-wssa0029-17310952","tags":["No Discounts"],"price":"8400.00","compare_at_price_max":"0.00","available":true,"url":"/products/cartier-santos-wssa0029-17310952","image":null,"variants":[]}""",
                """{"title":"Santos de Cartier Medium Model | 35mm, Steel, Green Dial","vendor":"Cartier","type":"Watches","handle":"cartier-santos-wssa0061-17311435","tags":[],"price":"8400.00","compare_at_price_max":"0.00","available":true,"url":"/products/cartier-santos-wssa0061-17311435","image":null,"variants":[]}""",
            )
        }
        val q = query("Cartier", "Santos de Cartier Medium, Steel, Silver Dial", "WSSA0029")
        val offers = ShopSiteSource(http).search(q, context(ShopSite("Watches of Switzerland", "watchesofswitzerland.com", userAdded = false, currency = "USD")))
        val relevant = offers.filter { OfferFilter.isRelevant(it.title, q, it.matchText) }

        assertEquals(listOf("WSSA0029", "Cartier Santos de Cartier Medium, Steel, Silver Dial"), searched)
        assertEquals("https://www.watchesofswitzerland.com/products/cartier-santos-wssa0029-17310952", relevant.single().url)
        assertEquals(8400.0, relevant.single().price, 0.0)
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
    fun `a store that converts its prices is read in the currency it answered in`() = runBlocking {
        // Isotope's home currency is the pound, but it answers the app in dollars and says so in a cookie.
        routes["www.isotopewatches.com/search/suggest.json"] = {
            shopProducts(
                """{"title":"Mercury Rosato","vendor":"Isotope","type":"Watch","handle":"isotope-mercury-rosato","tags":[],"price":"2183.00","available":true,"url":"/products/isotope-mercury-rosato","image":null,"variants":[]}""",
            ).addHeader("Set-Cookie", "cart_currency=USD; path=/; SameSite=Lax")
        }
        val store = ShopSite("Isotope", "isotopewatches.com", userAdded = false, currency = "GBP", brand = "Isotope")
        val offer = ShopSiteSource(http).search(query("Isotope", "Mercury Rosato", ""), context(store)).single()
        assertEquals(2183.0, offer.price, 0.0)
        assertEquals("USD", offer.currency)

        // A store that doesn't say is read in its home currency.
        routes["www.isotopewatches.com/search/suggest.json"] = {
            shopProducts(
                """{"title":"Mercury Rosato","vendor":"Isotope","type":"Watch","handle":"isotope-mercury-rosato","tags":[],"price":"1990.00","available":true,"url":"/products/isotope-mercury-rosato","image":null,"variants":[]}""",
            )
        }
        assertEquals("GBP", ShopSiteSource(http).search(query("Isotope", "Mercury Rosato", ""), context(store)).single().currency)
    }

    @Test
    fun `a brand's own store is searched by model, matched without its name in the title, and only for its own brand`() = runBlocking {
        // Trafford's store titles its watches "Daytripper - Violet Crown" and also sells bracelets for them.
        val searched = mutableListOf<String?>()
        routes["www.traffordwatchco.com/search/suggest.json"] = { r ->
            searched += r.requestUrl!!.queryParameter("q")
            shopProducts(
                """{"title":"Daytripper - Violet Crown","vendor":"Trafford Watch Co.","type":"Daytripper","handle":"daytripper-violet-crown","tags":[],"price":"799.00","available":true,"url":"/products/daytripper-violet-crown?_pos=1","image":null,"variants":[]}""",
                """{"title":"Daytripper - Core","vendor":"Trafford Watch Co.","type":"Daytripper","handle":"daytripper-core","tags":[],"price":"799.00","available":true,"url":"/products/daytripper-core?_pos=2","image":null,"variants":[]}""",
                """{"title":"Daytripper/Touring GMT Bracelet","vendor":"Trafford Watch Co.","type":"","handle":"touring-gmt-bracelet","tags":[],"price":"149.00","available":true,"url":"/products/touring-gmt-bracelet","image":null,"variants":[]}""",
            )
        }
        val store = ShopSite("Trafford Watch Co.", "traffordwatchco.com", userAdded = false, currency = "USD", brand = "Trafford Watch Co.")
        val q = query("Trafford Watch Co.", "Daytripper Violet Crown", "")
        val offers = ShopSiteSource(http).search(q, context(store))
        val relevant = offers.filter { OfferFilter.isRelevant(it.title, q, it.matchText) }

        assertEquals("searched by model, without the brand", listOf("Daytripper Violet Crown"), searched)
        assertEquals(listOf("Trafford Watch Co. Daytripper - Violet Crown"), relevant.map { it.title })
        assertEquals(799.0, relevant.single().price, 0.0)

        val rolex = ShopSiteSource(http).search(query("Rolex", "Submariner Date", "126610LN"), context(store))
        assertTrue("a brand store isn't asked about other brands", rolex.isEmpty())
        assertEquals(1, searched.size)
    }

    @Test
    fun `a brand's own page for the watch counts even when its search leaves out the reference`() = runBlocking {
        // Shinola's search answers "Runwell Watch - Black" for the 41 mm and the 47 mm alike, without references.
        routes["www.shinola.com/search/suggest.json"] = { r ->
            if (r.requestUrl!!.queryParameter("q") != "Runwell 41mm Black") shopProducts()
            else shopProducts(
                """{"title":"Runwell Watch - Black","vendor":"Shinola","type":"Runwell","handle":"runwell-watch-black","tags":[],"price":"750.00","compare_at_price_max":"750.00","available":true,"url":"/products/runwell-watch-black?_pos=1","image":null,"variants":[]}""",
                """{"title":"Runwell Watch - Black","vendor":"Shinola","type":"Runwell","handle":"runwell-watch-black-41mm","tags":[],"price":"600.00","compare_at_price_max":"750.00","available":true,"url":"/products/runwell-watch-black-41mm?_pos=2","image":null,"variants":[]}""",
                """{"title":"20mm Black Leather Watch Strap - Black","vendor":"Shinola","type":"RR","handle":"20mm-black-leather-watch-strap-black-4","tags":[],"price":"125.00","compare_at_price_max":"125.00","available":true,"url":"/products/20mm-black-leather-watch-strap-black-4","image":null,"variants":[]}""",
            )
        }
        val store = ShopSite("Shinola", "shinola.com", userAdded = false, currency = "USD", brand = "Shinola")
        val q = query("Shinola", "Runwell 41mm Black", "S0110000020")
        suspend fun matches(officialUrl: String?) = ShopSiteSource(http).search(q, context(store).copy(officialUrl = officialUrl))
            .filter { OfferFilter.isRelevant(it.title, q, it.matchText) }

        val offer = matches("https://www.shinola.com/products/runwell-watch-black-41mm").single()
        assertEquals("https://www.shinola.com/products/runwell-watch-black-41mm", offer.url)
        assertEquals(600.0, offer.price, 0.0)
        assertEquals("on sale", 750.0, offer.originalPrice!!, 0.0)
        assertTrue("without the watch's page, neither can be told apart", matches(null).isEmpty())
    }

    @Test
    fun `search shows watches the shops list, without straps, jewellery or unrelated models`() = runBlocking {
        // Henne's search for "Speedmaster" also returns GMT-Masters, and both shops sell straps and jewellery.
        routes["www.hennejewelers.com/search/suggest.json"] = {
            shopProducts(
                """{"title":"PRE-OWNED 2026 42MM OMEGA SPEEDMASTER MOONWATCH","vendor":"Henne Jewelers Estate Watch Purchases","type":"Watches - Watches","handle":"pre-owned-omega-speedmaster","tags":[],"price":"6950.00","available":true,"url":"/products/pre-owned-omega-speedmaster","image":null,"variants":[]}""",
                """{"title":"GMT-Master II","vendor":"Rolex Certified Pre-Owned","type":"GMT-Master II","handle":"rolex-cpo-gmt","tags":[],"price":"18500.00","available":true,"url":"/products/rolex-cpo-gmt","image":null,"variants":[]}""",
                """{"title":"14K YELLOW GOLD SPEEDMASTER CHARM","vendor":"Henne Jewelers","type":"Fashion Jewelry - Gold","handle":"charm","tags":[],"price":"450.00","available":true,"url":"/products/charm","image":null,"variants":[]}""",
            )
        }
        routes["www.teddybaldassarre.com/search/suggest.json"] = {
            shopProducts(
                """{"title":"Speedmaster Moonwatch Professional Sapphire 42mm","vendor":"OMEGA","type":"Watches","handle":"omega-speedmaster-sapphire","tags":["O31030425001002"],"price":"9000.00","available":true,"url":"/products/omega-speedmaster-sapphire","image":"//cdn.shopify.com/speedy.jpg","variants":[]}""",
                """{"title":"Speedmaster Moonwatch Professional Hesalite 42mm","vendor":"OMEGA","type":"Watches","handle":"omega-speedmaster-hesalite","tags":[],"price":"7800.00","available":false,"url":"/products/omega-speedmaster-hesalite","image":null,"variants":[]}""",
                """{"title":"Omega Official Speedmaster Nylon Strap","vendor":"OMEGA","type":"Straps","handle":"omega-strap","tags":[],"price":"260.00","available":true,"url":"/products/omega-strap","image":null,"variants":[]}""",
            )
        }
        val sites = listOf(
            ShopSite("Henne Jewelers", "hennejewelers.com", userAdded = false, currency = "USD"),
            ShopSite("Teddy Baldassarre", "teddybaldassarre.com", userAdded = false, currency = "USD"),
        )
        val found = ShopSiteSource(http).browse("Speedmaster", sites, fallbackCurrency = "USD")

        assertEquals(
            listOf(
                "PRE-OWNED 2026 42MM OMEGA SPEEDMASTER MOONWATCH" to "Henne Jewelers",
                "Omega Speedmaster Moonwatch Professional Sapphire 42mm" to "Teddy Baldassarre",
            ),
            found.map { it.title to it.seller },
        )
        assertEquals(listOf("Pre-owned", null), found.map { it.condition })
        assertEquals("https://cdn.shopify.com/speedy.jpg", found[1].imageUrl)
    }

    @Test
    fun `pre-owned shop listings are kept apart from new ones when tracking prices`() = runBlocking {
        // Henne sells certified pre-owned Rolex alongside new watches.
        routes["www.hennejewelers.com/search/suggest.json"] = {
            shopProducts(
                """{"title":"Submariner Date","vendor":"Rolex Certified Pre-Owned","type":"Submariner","handle":"rolex-cpo-126610ln","tags":["126610LN"],"price":"13900.00","available":true,"url":"/products/rolex-cpo-126610ln","image":null,"variants":[]}""",
            )
        }
        val site = ShopSite("Henne Jewelers", "hennejewelers.com", userAdded = false, currency = "USD")
        fun query(condition: ConditionFilter) = PriceQuery("Rolex", "Submariner Date", "126610LN", "Rolex 126610LN", condition, "USD")

        val any = ShopSiteSource(http).search(query(ConditionFilter.ANY), context(site))
        assertEquals("Rolex Submariner Date", any.single().title)
        assertEquals("Pre-owned", any.single().condition)
        assertEquals(1, ShopSiteSource(http).search(query(ConditionFilter.PRE_OWNED), context(site)).size)
        assertTrue(ShopSiteSource(http).search(query(ConditionFilter.NEW), context(site)).isEmpty())
    }

    @Test
    fun `reviews use one name per publication and leave out shops and Hodinkee`() = runBlocking {
        routes["news.google.com/rss/search"] = {
            MockResponse().setHeader("Content-Type", "application/rss+xml").setBody(
                """<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"><channel><title>Google News</title>
                <item><title>Hands-on with the Tudor Black Bay Fifty-Eight - Fratello Watches</title><link>https://news.google.com/rss/articles/a</link>
                  <pubDate>Tue, 08 Dec 2026 10:00:00 GMT</pubDate><source url="https://www.fratellowatches.com">Fratello Watches</source></item>
                <item><title>Tudor Black Bay Fifty-Eight 39mm - Monochrome Shop</title><link>https://news.google.com/rss/articles/b</link>
                  <pubDate>Mon, 07 Dec 2026 10:00:00 GMT</pubDate><source url="https://shop.monochrome-watches.com">Monochrome Shop</source></item>
                <item><title>A week on the wrist with the Black Bay Fifty-Eight - Hodinkee</title><link>https://news.google.com/rss/articles/d</link>
                  <pubDate>Mon, 07 Dec 2026 09:00:00 GMT</pubDate><source url="https://www.hodinkee.com">Hodinkee</source></item>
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
