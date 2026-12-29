package com.watchwatcher.app.data.catalog

import kotlinx.coroutines.withTimeoutOrNull
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.price.ShopifyCurrency
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.settings.SettingsRepository
import java.net.Proxy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The daily check of the brands' own stores that adds their new watches to the database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class NewReleasesTest {

    private lateinit var context: Context
    private lateinit var db: WatchDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var catalog: CatalogRepository
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context)
        catalog = CatalogRepository(context, db.catalogDao(), Http(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()), settings)
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.startsWith("/products.json") -> storePage
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start()
        }
    }

    /** What the store's product list answers right now. */
    private var storePage = MockResponse().setResponseCode(404)
    private var quotedCurrency = "USD"

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    /** One store on the test server. Each test uses its own brand, so remembered places don't mix. */
    private fun finder(brand: String, homeCurrency: String = "USD") = NewReleaseFinder(
        Http(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()),
        catalog,
        settings,
        stores = { listOf(ReleaseStore(brand, server.url("/").toString(), homeCurrency)) },
        spacingMs = 0,
    )

    private fun product(
        handle: String,
        title: String,
        published: String,
        created: String = published,
        type: String = "Watch",
        price: String = "695.00",
        tags: String = "[\"automatic\"]",
        body: String = "",
    ) = """
        {"title": "$title", "handle": "$handle", "product_type": "$type", "tags": $tags,
         "published_at": "$published", "created_at": "$created", "body_html": "$body",
         "variants": [{"price": "$price"}], "images": [{"src": "//cdn.example.com/$handle.jpg"}]}
    """.trimIndent()

    /** A product list, priced in [quotedCurrency]: Shopify names the currency it answered in with a cookie. */
    private fun page(vararg products: String) = MockResponse()
        .addHeader("Set-Cookie", "cart_currency=$quotedCurrency; path=/; SameSite=Lax")
        .setBody("""{"products": [${products.joinToString(",")}]}""")

    private val oldWatch = product("field-36", "Field 36", "2026-10-01T10:00:00-04:00")

    @Test
    fun `stores are read one at a time, and a "too many requests" leaves the rest for tomorrow`() = runBlocking {
        storePage = MockResponse().setResponseCode(429)
        val finder = NewReleaseFinder(
            Http(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()),
            catalog,
            settings,
            stores = { listOf("Throttled A", "Throttled B", "Throttled C").map { ReleaseStore(it, server.url("/").toString(), "USD") } },
            spacingMs = 0,
        )
        val before = server.requestCount

        assertTrue(finder.check().isEmpty())
        assertEquals("stops asking after the first refusal", 1, server.requestCount - before)
        val marks = settings.releaseMarks()
        assertTrue("stores not read keep their place", listOf("Throttled A", "Throttled B", "Throttled C").none { it in marks })
    }

    @Test
    fun `a check that's cut short keeps what it already did`() = runBlocking {
        val brand = "Cutshort"
        storePage = page(oldWatch)
        finder(brand).check()
        storePage = page(product("new-one", "Cutshort New One Watch", "2026-12-06T09:00:00-05:00"), oldWatch)
        MockWebServer().use { silent ->
            silent.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE))
            silent.start()
            val two = NewReleaseFinder(
                Http(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()), catalog, settings,
                stores = { listOf(ReleaseStore(brand, server.url("/").toString(), "USD"), ReleaseStore("Silent", silent.url("/").toString(), "USD")) },
                spacingMs = 0,
            )
            // Android stops background work that takes too long, here while the second store keeps it waiting.
            assertEquals(null, withTimeoutOrNull(3_000) { two.check() })
        }
        assertEquals(listOf("New One"), settings.recentReleases.first().mapNotNull { catalog.get(it) }.filter { it.brand == brand }.map { it.model })
        assertTrue("isn't announced or added again", finder(brand).check().isEmpty())
    }

    @Test
    fun `the first check only remembers where each store stands`() = runBlocking {
        storePage = page(oldWatch)

        val added = finder("Firstcheck").check()

        assertTrue("what's already in the store isn't new", added.isEmpty())
        assertEquals(0, db.catalogDao().count())
        assertNotNull(settings.releaseMarks()["Firstcheck"])
        assertTrue(settings.current().lastReleaseCheck > 0)
        assertEquals("/products.json?limit=${NewReleaseFinder.PAGE_SIZE}", server.takeRequest().path)
    }

    @Test
    fun `a watch published since the last check is added, and nothing else`() = runBlocking {
        val brand = "Newbrand"
        val finder = finder(brand)
        storePage = page(oldWatch)
        finder.check()

        val release = product(
            "field-pro-39", "Newbrand Field Pro 39 Watch", "2026-12-05T09:00:00-05:00",
            body = "<p>Our new field watch.&nbsp;Case diameter: 39mm, powered by the automatic Sellita SW200-1.</p><p>Limited run.</p>",
        )
        storePage = page(
            release,
            product("nato-olive", "Olive NATO strap", "2026-12-05T09:00:00-05:00", type = "Strap", price = "45.00"),
            product("gift", "Gift Card", "2026-12-05T09:00:00-05:00", type = "", price = "100.00"),
            product("deposit", "Field Pro 39 deposit", "2026-12-05T09:00:00-05:00"),
            product("field-36-back", "Field 36 (restock)", "2026-12-04T09:00:00-05:00", created = "2025-01-10T09:00:00-05:00"),
            product("wallet", "Canvas Watch Wallet - Navy", "2026-12-05T09:00:00-05:00", type = "Watch Wallet", price = "155.00"),
            product("display", "Display 4 watches totem", "2026-12-05T09:00:00-05:00", type = "Display", price = "198.00"),
            product("evening", "An Evening at the Track", "2026-12-05T09:00:00-05:00", type = "", price = "125.00", tags = "[]",
                body = "Join us for drinks and racing with the team."),
            product("config", "Configuration", "2026-12-05T09:00:00-05:00", type = "cpb_ordered", price = "3211.00"),
            product("field-pro-39-early", "Field Pro 39 Exclusive Access", "2026-12-05T09:00:00-05:00"),
            oldWatch,
        )
        val added = finder.check()

        assertEquals(listOf("Field Pro 39"), added.map { it.model })
        val w = catalog.get(added.single().id)!!
        assertEquals(brand, w.brand)
        assertEquals(CatalogWatchEntity.SOURCE_RELEASE, w.source)
        assertEquals(695.0, w.msrp!!, 0.0)
        assertEquals(39.0, w.caseDiameterMm!!, 0.0)
        assertEquals("Automatic", w.movementType)
        assertEquals("Sellita SW200-1", w.movement)
        assertEquals("https://cdn.example.com/field-pro-39.jpg", w.imageUrl)
        assertTrue(w.manufacturerUrl!!.endsWith("/products/field-pro-39"))
        assertTrue("it can be searched for", catalog.search("field pro 39").any { it.id == w.id })
        assertEquals(w.id, catalog.newReleases.first().first().id)

        // The same list again: nothing new, nothing doubled.
        storePage = page(release, oldWatch)
        assertTrue(finder.check().isEmpty())
        assertEquals(1, db.catalogDao().count())
    }

    @Test
    fun `a release the database already has isn't added again`() = runBlocking {
        val finder = finder("Knownbrand")
        storePage = page(oldWatch)
        finder.check()
        // The database has it under a different address for the same product, and under a different name.
        val url = "https://knownbrand.example/en/products/diver-40-%E7%AA%AA?variant=1"
        catalog.upsert(CatalogWatchDto(brand = "Knownbrand", model = "Diver Forty", manufacturerUrl = url).toEntity(CatalogWatchEntity.SOURCE_BUNDLED))

        storePage = page(product("diver-40-窪", "Diver 40", "2026-12-06T09:00:00Z"))

        assertTrue(finder.check().isEmpty())
        assertEquals(1, db.catalogDao().count())
        assertEquals("diver-40-窪", CatalogRepository.productHandle(url))
    }

    @Test
    fun `a store that can't be reached is caught up on next time`() = runBlocking {
        val finder = finder("Flakybrand")
        storePage = page(oldWatch)
        finder.check()
        val mark = settings.releaseMarks()["Flakybrand"]

        storePage = MockResponse().setResponseCode(503)
        assertTrue(finder.check().isEmpty())
        assertEquals("the store keeps its place", mark, settings.releaseMarks()["Flakybrand"])

        storePage = page(product("pilot-38", "Pilot 38", "2026-12-07T09:00:00Z"), oldWatch)
        assertEquals(listOf("Pilot 38"), finder.check().map { it.model })
    }

    @Test
    fun `a release is priced in the currency the store answers in`() = runBlocking {
        // Stores that sell abroad convert their prices: a British store can answer in dollars.
        val finder = finder("Britbrand", homeCurrency = "GBP")
        quotedCurrency = "USD"
        storePage = page(oldWatch)
        finder.check()

        storePage = page(product("mercury", "Mercury Rosato", "2026-11-27T09:00:00Z", price = "2183.00"), oldWatch)
        val w = finder.check().single()

        assertEquals(2183.0, w.msrp!!, 0.0)
        assertEquals("USD", w.msrpCurrency)
    }

    @Test
    fun `a store's currency is read from the cookie it answers with`() {
        fun headers(vararg cookies: String) = okhttp3.Headers.Builder().apply { cookies.forEach { add("Set-Cookie", it) } }.build()
        assertEquals("GBP", ShopifyCurrency.fromHeaders(headers("localization=GB; path=/", "cart_currency=gbp; path=/; SameSite=Lax")))
        assertEquals("USD", ShopifyCurrency.fromHeaders(headers("cart_currency=USD")))
        assertEquals(null, ShopifyCurrency.fromHeaders(headers("secure_customer_sig=; path=/")))
        assertEquals(null, ShopifyCurrency.fromHeaders(headers("cart_currency=dollars; path=/")))
    }

    @Test
    fun `store lists are read whichever way the store writes tags and pictures`() {
        val products = NewReleaseFinder.parseProducts(
            """{"products": [
                {"title": "Chrono", "handle": "chrono", "product_type": "", "tags": "Watches, New, automatic",
                 "published_at": "2026-12-01T00:00:00Z", "variants": [{"price": "1250.00"}],
                 "images": [{"src": "//cdn.example.com/chrono.jpg"}]},
                {"title": "", "handle": "blank", "published_at": "2026-12-01T00:00:00Z"},
                {"title": "No date", "handle": "no-date"}
            ]}""",
        )
        val p = products.single()
        assertEquals(listOf("Watches", "New", "automatic"), p.tags)
        assertEquals("https://cdn.example.com/chrono.jpg", p.imageUrl)
        assertEquals(1250.0, p.price!!, 0.0)
        assertEquals(p.publishedAt, p.createdAt)
        assertTrue(NewReleaseFinder.isWatch(p, "USD"))
        assertFalse("a ¥ price this low isn't a watch", NewReleaseFinder.isWatch(p.copy(price = 9_800.0), "JPY"))
        assertFalse(NewReleaseFinder.isWatch(p.copy(type = "Watch Straps"), "USD"))
        assertTrue("French for watch", NewReleaseFinder.isWatch(p.copy(type = "Montre", tags = emptyList()), "USD"))
        assertFalse("nothing says it's a watch", NewReleaseFinder.isWatch(p.copy(tags = emptyList(), description = "A night out with the team."), "USD"))
        assertTrue(NewReleaseFinder.isWatch(p.copy(tags = emptyList(), description = "A 38 mm case with a hand-wound movement."), "USD"))
    }

    @Test
    fun `a store that also sells straps, jewelry, clocks and cases adds only its watches`() {
        // Titles and product types as Shinola's store lists them; its types are model names, not "Watches".
        fun isWatch(title: String, type: String = "", description: String = "Polished stainless steel with a sapphire crystal.") =
            NewReleaseFinder.isWatch(StoreProduct(title, "h", type, listOf("full-price"), 650.0, null, description, publishedAt = 1L, createdAt = 1L), "USD")
        assertTrue(isWatch("Runwell Watch - Black", "Runwell"))
        assertTrue("sold with a strap", isWatch("Canfield Watch - Blue Tan Leather Strap", "Canfield"))
        assertTrue("no description", isWatch("Bixby Watch - Light Silver", "Bixby", description = ""))
        assertTrue(isWatch("Duck Automatic - Black", "Duck"))
        listOf(
            "20mm Black Leather Watch Strap - Black", "24mm Stainless Steel 3-Link Apple Watch Bracelet - Stainless Steel",
            "14\" Runwell Clock - Navy", "5 Bead Petoskey Ring", "Runwell Watch Pendant Necklace - White", "Heirloom Lapis Drop Earrings",
            "Signature Silver Statement Cuff", "Zip Travel Kit - Black", "Four Watch Travel Case - Tan", "Travel Watch Case - Black",
        ).forEach { assertFalse(it, isWatch(it)) }
        // Other stores: a strap named after the dash, and one made for a watch.
        assertTrue(isWatch("Pilot's Watch Mark XX 40mm - Blue on Leather Strap", "Watches"))
        assertFalse(isWatch("18mm Titanium Bracelet for Babylon 36mm Watches"))
        assertTrue("a ring-shaped date is part of the watch", isWatch("Teutonia II Ring Date 41 mm", "Watches"))
    }

    @Test
    fun `French listings are read too`() {
        fun item(title: String, description: String, tags: List<String> = emptyList()) =
            StoreProduct(title, "h", "", tags, 1290.0, null, description, publishedAt = 1L, createdAt = 1L)
        assertTrue(NewReleaseFinder.isWatch(item("Réf. 7505-2", "Chronomètre Étanche, Vert Olive"), "EUR"))
        assertTrue(NewReleaseFinder.isWatch(item("Figura Moka", "Sur la Figura Moka, la chaleur du cadran brun s’accorde avec le boîtier."), "EUR"))
        assertFalse(NewReleaseFinder.isWatch(item("Sangle 'PLD' Bleu Louise", "Bracelet en nylon extensible 20mm"), "EUR"))
        assertFalse(NewReleaseFinder.isWatch(item("Vesper Mesh", "Bracelet exclusivement compatible avec la Réf. 5303"), "EUR"))
        assertFalse(NewReleaseFinder.isWatch(item("Étui de transport", "L'étui de transport en veau velours"), "EUR"))
        assertFalse(NewReleaseFinder.isWatch(item("Chemise Aloha", "A journey, ocean blue"), "EUR"))
        assertFalse(
            "a strap that mentions the watch it fits",
            NewReleaseFinder.isWatch(item("Marron Grainé", "Le bracelet habille la montre d’un brun profond.", listOf("bracelets")), "EUR"),
        )
        assertFalse("a strap's 20 mm width isn't a case size", NewReleaseFinder.isWatch(item("Flat White", "Alligator leather, 20 mm"), "USD"))
    }

    @Test
    fun `store titles become clean model names`() {
        assertEquals("Field Pro 39", NewReleaseFinder.modelName("Newbrand", "Newbrand Field Pro 39 Watch"))
        assertEquals("Metric", NewReleaseFinder.modelName("Brew", "The Metric (Pre-Order)"))
        assertEquals("Tempest", NewReleaseFinder.modelName("Cincinnati Watch Company", "Cincinnati Tempest"))
        assertEquals("Ascent 39", NewReleaseFinder.modelName("Traska", "Traska - Ascent 39"))
        assertEquals("Watch", NewReleaseFinder.modelName("Brew", "Watch"))
        assertEquals("Mantis (Gen2)", NewReleaseFinder.modelName("Studio Underd0g", "Mantis (Gen2) Exclusive Access"))
        fun item(title: String, handle: String) = StoreProduct(title, handle, "Watches", emptyList(), 1100.0, null, "", 1L, 1L)
        val early = item("0vercast Exclusive Access", "04ovca_ea")
        assertEquals(
            "a members-only copy links to the public page",
            "04ovca",
            NewReleaseFinder.publicListing(early, listOf(early, item("0vercast", "04ovca")), "Studio Underd0g").handle,
        )
        assertEquals("04ovca_ea", NewReleaseFinder.publicListing(early, listOf(early), "Studio Underd0g").handle)
    }

    @Test
    fun `brand stores with a product list are checked, in their own currency`() {
        val stores = NewReleaseFinder.brandStores()
        val byBrand = stores.associateBy { it.brand }
        assertTrue(stores.size >= 20)
        assertEquals(Shops.BRAND_STORES.count { it.shopify }, stores.size)
        assertEquals("https://www.traskawatch.com", byBrand["Traska"]?.baseUrl)
        assertEquals("GBP", byBrand["Isotope"]?.currency)
        assertFalse("its store has no product list", "Albishorn" in byBrand)
    }

    @Test
    fun `the auto-add switch is kept in backups`() = runBlocking {
        settings.setAutoAddReleases(false)
        val backup = settings.backupSettings()
        settings.setAutoAddReleases(true)
        settings.restoreSettings(backup)
        assertFalse(settings.current().autoAddReleases)

        settings.restoreSettings(backup.copy(autoAddReleases = null))
        assertFalse("a backup from before the switch existed leaves it alone", settings.current().autoAddReleases)
        settings.setAutoAddReleases(true)
    }
}
