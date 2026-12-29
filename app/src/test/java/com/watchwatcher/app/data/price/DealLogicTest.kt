package com.watchwatcher.app.data.price

import com.watchwatcher.app.data.db.ConditionFilter
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.net.LinkOnlyException
import com.watchwatcher.app.data.net.LinkOnlySites
import com.watchwatcher.app.data.settings.AppSettings
import com.watchwatcher.app.data.specs.Manufacturers
import com.watchwatcher.app.ui.common.preferredFirst
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DealLogicTest {

    private val query = PriceQuery(
        brand = "Tudor",
        model = "Black Bay 58",
        reference = "M79030N-0001",
        text = "Tudor Black Bay 58 M79030N",
        condition = ConditionFilter.ANY,
        currency = "USD",
    )

    private fun found(title: String, price: Double, seller: String? = "Some Seller", url: String = "https://example.com/x", trusted: Boolean = false) =
        FoundOffer("test", "Test", seller, title, price, null, "USD", null, url, null, trustedBySource = trusted)

    private fun offer(price: Double, original: Double? = null, reputable: Boolean = true) = PriceOfferEntity(
        trackerId = 1, sourceId = "s", sourceName = "Source", seller = "Jomashop", title = "Tudor", price = price,
        originalPrice = original, currency = "USD", url = "https://jomashop.com/x", reputable = reputable,
    )

    private val tracker = PriceTrackerEntity(id = 1, brand = "Tudor", model = "Black Bay 58", reference = "M79030N-0001", query = "Tudor M79030N")

    @Test
    fun `relevant listings must contain the reference and not be accessories`() {
        assertTrue(OfferFilter.isRelevant("Tudor Black Bay 58 M79030N-0001 Black Dial 39mm", query))
        assertTrue(OfferFilter.isRelevant("TUDOR BB58 m79030n0001 full set", query))
        assertFalse(OfferFilter.isRelevant("Tudor Black Bay 58 box only M79030N-0001", query))
        assertFalse(OfferFilter.isRelevant("Strap for Tudor M79030N-0001", query))
        assertFalse(OfferFilter.isRelevant("Tudor Black Bay 41 M79540", query))
    }

    @Test
    fun `without a reference the brand and model words are required`() {
        val q = query.copy(reference = "", model = "Pelagos FXD")
        assertTrue(OfferFilter.isRelevant("Tudor Pelagos FXD Navy", q))
        assertFalse(OfferFilter.isRelevant("Tudor Pelagos 39", q))
    }

    @Test
    fun `outliers and median`() {
        val offers = listOf(4000.0, 4100.0, 4200.0, 4300.0, 900.0, 30000.0).map { found("Tudor M79030N-0001", it) }
        assertEquals(listOf(4000.0, 4100.0, 4200.0, 4300.0), OfferFilter.withoutOutliers(offers).map { it.price })
        assertEquals(4150.0, OfferFilter.median(listOf(4000.0, 4100.0, 4200.0, 4300.0))!!, 0.001)
        assertEquals(2.0, OfferFilter.median(listOf(3.0, 1.0, 2.0))!!, 0.001)
    }

    @Test
    fun `target price, drop and new low events`() {
        val t = tracker.copy(targetPrice = 3900.0, lastBestPrice = 4300.0, lowestEverPrice = 4100.0)
        val best = offer(3850.0)
        val events = DealAnalyzer.analyze(t, best, listOf(best), thresholdPercent = 5)
        assertTrue(events.any { it is DealEvent.BelowTarget })
        val drop = events.filterIsInstance<DealEvent.PriceDrop>().single()
        assertEquals(10, drop.percent)
        assertTrue(events.any { it is DealEvent.NewLow })
    }

    @Test
    fun `small drops below the threshold are ignored`() {
        val t = tracker.copy(lastBestPrice = 4300.0, lowestEverPrice = 4000.0)
        val best = offer(4250.0)
        assertTrue(DealAnalyzer.analyze(t, best, listOf(best), thresholdPercent = 5).isEmpty())
    }

    @Test
    fun `sale alerts only come from reputable sellers`() {
        val t = tracker.copy(lastBestPrice = 3600.0, lowestEverPrice = 3500.0)
        val sketchy = offer(3600.0, original = 4500.0, reputable = false)
        val dealer = offer(3700.0, original = 4300.0, reputable = true)
        val events = DealAnalyzer.analyze(t, dealer, listOf(sketchy, dealer), thresholdPercent = 5)
        val sale = events.filterIsInstance<DealEvent.OnSale>().single()
        assertEquals(3700.0, sale.offer.price, 0.001)
        assertEquals(13, sale.percent)
    }

    @Test
    fun `does not repeat an alert for a price already notified`() {
        val t = tracker.copy(targetPrice = 4000.0, lastNotifiedPrice = 3900.0, lastBestPrice = 3900.0, lowestEverPrice = 3900.0)
        val best = offer(3900.0)
        assertTrue(DealAnalyzer.analyze(t, best, listOf(best), thresholdPercent = 5).isEmpty())
    }

    @Test
    fun `an alert at a price is forgotten once the price has clearly gone back up`() {
        assertEquals(4000.0, DealAnalyzer.notifiedPriceAfterCheck(4000.0, 4100.0, thresholdPercent = 5)!!, 0.001)
        assertEquals(null, DealAnalyzer.notifiedPriceAfterCheck(4000.0, 4200.0, thresholdPercent = 5))
        assertEquals(4000.0, DealAnalyzer.notifiedPriceAfterCheck(4000.0, null, thresholdPercent = 5)!!, 0.001)
        assertEquals(null, DealAnalyzer.notifiedPriceAfterCheck(null, 4000.0, thresholdPercent = 5))
    }

    @Test
    fun `a cheaper deal after an alert is still news`() {
        val t = tracker.copy(lastNotifiedPrice = 4000.0, lastBestPrice = 4000.0, lowestEverPrice = 4000.0)
        val best = offer(3700.0, original = 4300.0)
        val events = DealAnalyzer.analyze(t, best, listOf(best), thresholdPercent = 5)
        assertTrue(events.any { it is DealEvent.OnSale } && events.any { it is DealEvent.PriceDrop })
    }

    @Test
    fun `the alert shown is the most important kind the user switched on`() {
        val best = offer(3700.0, original = 4300.0)
        val events = listOf(DealEvent.PriceDrop(best, 4000.0, 7), DealEvent.OnSale(best, 13), DealEvent.BelowTarget(best, 3800.0))
        assertTrue(DealAnalyzer.pick(events, notifySales = true, notifyPriceDrops = true) is DealEvent.BelowTarget)
        assertTrue(DealAnalyzer.pick(events, notifySales = true, notifyPriceDrops = false) is DealEvent.OnSale)
        assertTrue(DealAnalyzer.pick(events, notifySales = false, notifyPriceDrops = true) is DealEvent.BelowTarget)
        assertEquals(null, DealAnalyzer.pick(events, notifySales = false, notifyPriceDrops = false))
    }

    @Test
    fun `lookalike websites are not the brand or the shop`() {
        val trusted = Shops.DEFAULT_NAMES
        assertEquals("Rolex", com.watchwatcher.app.data.specs.Manufacturers.forUrl("https://www.rolex.com/watches/submariner")?.brand)
        assertEquals("Omega", com.watchwatcher.app.data.specs.Manufacturers.forUrl("https://boutique.omegawatches.com/x")?.brand)
        assertEquals(null, com.watchwatcher.app.data.specs.Manufacturers.forUrl("https://cheaprolex.com/submariner"))
        assertEquals(null, com.watchwatcher.app.data.specs.Manufacturers.forUrl("https://discountomegawatches.com/x"))
        assertFalse(ReputableSellers.evaluate(found("Rolex Submariner", 9000.0, seller = "Cheap Watches", url = "https://cheaprolex.com/sub"), trusted).reputable)
        assertEquals(null, Shops.match(null, "https://nothennejewelers.com/rolex"))
        assertEquals(Shops.HENNE, Shops.match(null, "https://www.hennejewelers.com/rolex"))
    }

    @Test
    fun `google shopping is searched in the country of the tracker's currency`() {
        assertEquals("us" to "USD", SerpApiShoppingSource.countryFor("USD"))
        assertEquals("uk" to "GBP", SerpApiShoppingSource.countryFor("gbp"))
        assertEquals("de" to "EUR", SerpApiShoppingSource.countryFor("EUR"))
        assertEquals("us" to "USD", SerpApiShoppingSource.countryFor("XYZ"))
    }

    @Test
    fun `reputable seller detection`() {
        val trusted = Shops.DEFAULT_NAMES
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = "Jomashop.com"), trusted).reputable)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = "Bob's Watches"), trusted).reputable)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = "Omega Boutique"), trusted).reputable)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = null, url = "https://www.omegawatches.com/watch-omega-speedmaster"), trusted).reputable)
        assertFalse(ReputableSellers.evaluate(found("x", 1.0, seller = "cheap-watchez-4u"), trusted).reputable)
    }

    @Test
    fun `henne jewelers is the preferred dealer until the user picks another`() {
        val trusted = Shops.DEFAULT_NAMES
        assertTrue("Henne Jewelers" in trusted)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = "Henne Jewelers"), trusted).reputable)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = null, url = "https://www.hennejewelers.com/products/tudor-black-bay"), trusted).reputable)
        assertEquals(Shops.HENNE, Shops.match("Henne", null))
        assertTrue(Shops.HENNE.isAuthorizedFor("Rolex"))
        assertTrue(Shops.HENNE.isAuthorizedFor("TAG Heuer"))
        val preferred = AppSettings().dealer
        assertEquals("Henne Jewelers", preferred)
        assertEquals(Shops.HENNE, Shops.forBrand("Omega", trusted, preferred).first())
        val links = PriceRepository.shopLinks("Tudor", "Black Bay 58", "M79030N-0001", trusted, preferred)
        assertEquals("Henne Jewelers", links.single { it.preferred }.name)
        assertTrue(links.first { it.preferred }.url.startsWith("https://www.hennejewelers.com/search?q="))
    }

    @Test
    fun `the preferred dealer comes first and is marked, wherever the watch can be bought`() {
        val trusted = Shops.DEFAULT_NAMES
        val bobs = "Bob's Watches"
        assertEquals(Shops.match(bobs, null), Shops.forBrand("Rolex", trusted, bobs).first())
        val links = PriceRepository.shopLinks("Rolex", "Submariner", "126610LN", trusted, bobs)
        assertEquals(listOf(bobs), links.filter { it.preferred }.map { it.name })
        // The brand's own site still opens the list; the preferred dealer is the first shop after it.
        assertEquals(bobs, links[1].name)
        assertTrue(Shops.isPreferredOffer("Bob's Watches", "https://www.bobswatches.com/rolex-submariner", "Rolex", bobs))
        assertFalse(Shops.isPreferredOffer("Henne Jewelers", "https://www.hennejewelers.com/products/x", "Rolex", bobs))

        // No preference: nothing is marked, and dealers confirmed for the brand come first.
        assertTrue(PriceRepository.shopLinks("Omega", "Speedmaster", "310.30.42.50.01.001", trusted, "").none { it.preferred })
        assertEquals(Shops.TEDDY_BALDASSARRE, Shops.forBrand("Omega", trusted, "").first())
    }

    @Test
    fun `the brand's own store can be the preferred dealer`() {
        val trusted = Shops.DEFAULT_NAMES
        val brand = Shops.BRAND_STORE_CHOICE
        val rolex = PriceRepository.shopLinks("Rolex", "Submariner", "126610LN", trusted, brand)
        assertEquals(listOf("Rolex boutique"), rolex.filter { it.preferred }.map { it.name })
        val monta = PriceRepository.shopLinks("Monta", "Atlas", "", trusted, brand)
        assertEquals(listOf("Monta store"), monta.filter { it.preferred }.map { it.name })
        assertTrue(Shops.isPreferredOffer(null, "https://www.rolex.com/watches/submariner/m126610ln-0001", "Rolex", brand))
        assertFalse(Shops.isPreferredOffer("Henne Jewelers", "https://www.hennejewelers.com/products/x", "Rolex", brand))
        // The Rolex site isn't the brand's own store for a Tudor.
        assertFalse(Shops.isPreferredOffer(null, "https://www.rolex.com/watches/submariner/m126610ln-0001", "Tudor", brand))
    }

    @Test
    fun `a preferred dealer switched off in the user's shops no longer counts`() {
        val withoutHenne = Shops.DEFAULT_NAMES - "Henne Jewelers"
        assertEquals("", AppSettings(trustedSellers = withoutHenne).dealer)
        assertTrue(PriceRepository.shopLinks("Tudor", "Black Bay 58", "M79030N-0001", withoutHenne, "").none { it.preferred })
        assertTrue(Shops.dealerChoices(withoutHenne).none { it.name == "Henne Jewelers" })
        // Single-brand stores aren't offered as a dealer; "the brand's own store" covers them.
        assertTrue(Shops.dealerChoices(Shops.DEFAULT_NAMES).none { it.type == ShopType.BOUTIQUE })
        assertEquals("Authorized dealer for Rolex, Tudor and TAG Heuer · 5501 Walnut Street, Pittsburgh, PA", Shops.describe(Shops.HENNE))
        assertEquals("Authorized dealer for Tudor, Omega, IWC and more", Shops.describe(Shops.TEDDY_BALDASSARRE))
        assertEquals(Shops.BRAND_STORE_CHOICE, AppSettings(preferredDealer = Shops.BRAND_STORE_CHOICE, trustedSellers = withoutHenne).dealer)
        assertEquals("", AppSettings(preferredDealer = "Not a shop").dealer)
    }

    @Test
    fun `offers from the preferred dealer are listed first, the rest keep their order`() {
        fun offer(seller: String, price: Double, url: String) = PriceOfferEntity(
            trackerId = 1, sourceId = "shops", sourceName = "Shops", seller = seller, title = "Black Bay 58",
            price = price, currency = "USD", url = url, reputable = true,
        )
        val offers = listOf(
            offer("Teddy Baldassarre", 4100.0, "https://teddybaldassarre.com/products/a"),
            offer("Bob's Watches", 4200.0, "https://www.bobswatches.com/b"),
            offer("Henne Jewelers", 4300.0, "https://www.hennejewelers.com/products/c"),
        )
        assertEquals(listOf(4300.0, 4100.0, 4200.0), offers.preferredFirst("Tudor", AppSettings()).map { it.price })
        // The pre-owned dealer the user prefers counts as well.
        assertEquals(listOf(4200.0, 4300.0, 4100.0), offers.preferredFirst("Tudor", AppSettings(preferredPreOwned = "Bob's Watches")).map { it.price })
        assertEquals(offers, offers.preferredFirst("Tudor", AppSettings(preferredDealer = "", preferredPreOwned = "")))
    }

    @Test
    fun `pre-owned watches are looked for at Bezel first, then other businesses that check what they sell`() {
        val trusted = Shops.DEFAULT_NAMES
        assertEquals("Bezel", AppSettings().preOwnedDealer)
        val links = PriceRepository.preOwnedLinks("Rolex", "Submariner", "124060", trusted, AppSettings().preOwnedDealer)
        assertEquals("Bezel", links.first().name)
        assertTrue(links.first().preferred)
        assertEquals("https://shop.getbezel.com/explore?searchQuery=Rolex%20124060", links.first().url)
        assertEquals("Authenticated marketplace · Santa Monica, CA · Checks every watch before it ships", links.first().subtitle)
        val analogShift = links.single { it.name == "Analog:Shift" }
        assertEquals("https://www.analogshift.com/search?q=Rolex%20124060", analogShift.url)
        assertEquals("Pre-owned specialist · Part of Watches of Switzerland", analogShift.subtitle)
        assertEquals(1, links.count { it.preferred })
        // Henne and Louis Anthony sell pre-owned Rolex, not pre-owned Tudor. New watches would hide it, so the search says so.
        assertTrue("pre-owned" in links.single { it.name == "Henne Jewelers" }.url.lowercase())
        assertTrue(PriceRepository.preOwnedLinks("Tudor", "Black Bay", "", trusted).none { it.name in setOf("Henne Jewelers", "Louis Anthony Jewelers") })
        assertTrue(links.none { l -> listOf("ebay", "chrono24", "crownandcaliber", "hodinkee").any { it in l.url } })
        // Switched off, or another one preferred.
        assertEquals("", AppSettings(trustedSellers = trusted - "Bezel").preOwnedDealer)
        assertEquals("Bob's Watches", PriceRepository.preOwnedLinks("Rolex", "Submariner", "", trusted, "Bob's Watches").first().name)
        assertTrue("a dealer that sells only new watches isn't offered", Shops.preOwnedChoices(trusted).none { it.name == "Teddy Baldassarre" })
        // The list of places to buy new has only dealers of new watches.
        assertTrue(PriceRepository.shopLinks("Rolex", "Submariner", "124060", trusted).none { it.name in setOf("Bob's Watches", "Analog:Shift", "Bezel") })
        assertTrue("a shop that closed leaves saved lists", "Crown & Caliber" !in Shops.withNewShops(setOf("Crown & Caliber", "Jomashop"), known = trusted))
    }

    @Test
    fun `Bezel is trusted by its own name and address only, and linked rather than read`() {
        val trusted = Shops.DEFAULT_NAMES
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = "Bezel"), trusted).reputable)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = null, url = "https://shop.getbezel.com/watches/rolex/submariner"), trusted).reputable)
        // "Bezel" is an everyday watch word: a seller that merely starts with it is someone else.
        listOf("Bezel Barn", "Bezels & Parts", "BezelHouse").forEach { assertNull(it, Shops.match(it, null)) }
        assertNull(Shops.match(null, "https://www.notgetbezel.com/watch"))
        assertFalse(Shops.isMarketplace("Bezel", Shops.BEZEL.homepage))
        // Installed before Bezel was on the list, with a list of the user's own: it's added.
        assertTrue("Bezel" in Shops.withNewShops(trusted - "Bezel" - "Jomashop", known = trusted - "Bezel"))

        assertEquals("Bezel", LinkOnlySites.nameFor("https://shop.getbezel.com/explore/rolex"))
        assertEquals("Bezel", LinkOnlySites.nameFor("getbezel.com"))
        assertNull(LinkOnlySites.nameFor("https://www.analogshift.com/products/bezel"))
        assertThrows(LinkOnlyException::class.java) { runBlocking { Http(OkHttpClient()).fetch("https://shop.getbezel.com/listings/1") } }
        assertTrue(PriceRepository.whyNotTracked("https://shop.getbezel.com/listings/1").orEmpty().startsWith("Bezel doesn't let apps read its pages"))
        assertTrue(PriceRepository.whyNotTracked("https://www.ebay.com/itm/1").orEmpty().startsWith("Marketplace listings"))
        assertNull(PriceRepository.whyNotTracked("https://www.hennejewelers.com/products/x"))
    }

    @Test
    fun `louis anthony jewelers is a reputable authorized rolex and tudor dealer`() {
        val trusted = Shops.DEFAULT_NAMES
        assertTrue("Louis Anthony Jewelers" in trusted)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = null, url = "https://www.louisanthony.com/products/m7939a1a0nu-0001"), trusted).reputable)
        assertEquals(Shops.LOUIS_ANTHONY, Shops.match("Louis Anthony Jewelry", null))
        assertEquals(Shops.LOUIS_ANTHONY, Shops.match(null, "https://www.louisanthony.com/products/rolex-submariner-m126610ln-0001"))
        assertTrue(Shops.LOUIS_ANTHONY.isAuthorizedFor("Rolex"))
        assertTrue(Shops.LOUIS_ANTHONY.isAuthorizedFor("TUDOR"))
        assertFalse(Shops.LOUIS_ANTHONY.isAuthorizedFor("Omega"))
        assertTrue(Shops.LOUIS_ANTHONY.shopify)
        assertTrue(Shops.dealerChoices(trusted).any { it.name == "Louis Anthony Jewelers" })
        // It can be the preferred dealer: listed first and marked.
        val links = PriceRepository.shopLinks("Rolex", "Submariner", "126610LN", trusted, "Louis Anthony Jewelers")
        assertEquals("Louis Anthony Jewelers", links.single { it.preferred }.name)
        assertTrue(links.single { it.preferred }.url.startsWith("https://www.louisanthony.com/search?q="))
        assertEquals("Authorized dealer for Rolex and Tudor · 1775 North Highland Road, Pittsburgh, PA", Shops.describe(Shops.LOUIS_ANTHONY))
    }

    @Test
    fun `teddy baldassarre is a reputable authorized dealer`() {
        val trusted = Shops.DEFAULT_NAMES
        assertTrue("Teddy Baldassarre" in trusted)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = "Teddy Baldassarre"), trusted).reputable)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = null, url = "https://teddybaldassarre.com/products/tudor-black-bay-58"), trusted).reputable)
        assertTrue(Shops.TEDDY_BALDASSARRE.isAuthorizedFor("Tudor"))
        assertTrue(Shops.TEDDY_BALDASSARRE.isAuthorizedFor("Nomos Glashutte"))
        // Henne stays the default dealer; the other authorized dealers for the brand come next.
        assertEquals(listOf(Shops.HENNE, Shops.LOUIS_ANTHONY, Shops.TEDDY_BALDASSARRE), Shops.forBrand("Tudor", trusted, Shops.DEFAULT_PREFERRED).take(3))
        assertEquals(Shops.TEDDY_BALDASSARRE, Shops.forBrand("Omega", trusted, Shops.DEFAULT_PREFERRED)[1])
    }

    @Test
    fun `watches of switzerland is an authorized cartier dealer`() {
        val trusted = Shops.DEFAULT_NAMES
        val wos = Shops.WATCHES_OF_SWITZERLAND
        assertTrue(wos.name in trusted)
        assertTrue(wos.isAuthorizedFor("Cartier"))
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = null, url = "https://www.watchesofswitzerland.com/products/cartier-santos-wssa0029-17310952"), trusted).reputable)
        assertEquals(1, Shops.all.count { it.name == wos.name })
        // Your dealer stays first; Watches of Switzerland comes ahead of shops that don't sell new Cartier.
        val order = Shops.forBrand("Cartier", trusted, Shops.DEFAULT_PREFERRED)
        assertEquals(Shops.HENNE, order.first())
        assertTrue(order.indexOf(wos) < order.indexOf(Shops.TEDDY_BALDASSARRE))
        assertTrue(order.indexOf(wos) < order.indexOf(Shops.LOUIS_ANTHONY))
    }

    @Test
    fun `microbrands sell from their own store, which only shows up for that brand`() {
        val trusted = Shops.DEFAULT_NAMES
        val monta = Shops.brandStore("Monta")!!
        assertEquals(ShopType.BOUTIQUE, monta.type)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = null, url = "https://www.montawatch.com/products/monta-triumph"), trusted).reputable)
        assertEquals(monta, Shops.forBrand("Monta", trusted).first { it.type == ShopType.BOUTIQUE })
        assertTrue("other brands' stores aren't offered for a Rolex", Shops.forBrand("Rolex", trusted).none { it.type == ShopType.BOUTIQUE })
        assertEquals("Studio Underd0g", Shops.brandStore(Manufacturers.forBrand("Studio Underdog")!!.brand)?.name)

        val links = PriceRepository.shopLinks("Oak & Oscar", "Olmsted 38", "", trusted)
        assertEquals("Oak & Oscar store", links.first().name)
        assertEquals("https://www.oakandoscar.com/search?q=Olmsted%2038", links.first().url.replace("+", "%20"))
        assertEquals("the store isn't listed twice", 1, links.count { "oakandoscar.com" in it.url })
    }

    @Test
    fun `shops added in an update are switched on for customised lists`() {
        val oldDirectory = Shops.DEFAULT_NAMES - "Teddy Baldassarre"
        val customised = oldDirectory - "Jomashop" + "My Local Jeweler"
        val merged = Shops.withNewShops(customised, known = oldDirectory)
        assertTrue("Teddy Baldassarre" in merged)
        assertFalse("a shop the user removed stays removed", "Jomashop" in merged)
        assertTrue("My Local Jeweler" in merged)
        assertEquals(customised, Shops.withNewShops(customised, known = Shops.DEFAULT_NAMES))
    }

    @Test
    fun `marketplaces are never reputable`() {
        val trusted = Shops.DEFAULT_NAMES + "eBay"
        listOf(
            found("x", 1.0, seller = "eBay - luxe_deals_88"),
            found("x", 1.0, seller = "ebayseller123", url = "https://www.ebay.com/itm/1", trusted = true),
            found("x", 1.0, seller = "Chrono24", url = "https://www.chrono24.com/rolex/x.htm"),
            found("x", 1.0, seller = "Amazon.com - Seller"),
            found("x", 1.0, seller = "Walmart - WatchDealz"),
        ).forEach { offer -> assertFalse(offer.seller ?: offer.url, ReputableSellers.evaluate(offer, trusted).reputable) }
        assertTrue(Shops.isMarketplace(null, "https://m.ebay.co.uk/itm/2"))
        assertFalse(Shops.isMarketplace("Henne Jewelers", "https://www.hennejewelers.com/"))
        assertTrue(Shops.all.none { Shops.isMarketplace(it.name, it.homepage) })
    }

    @Test
    fun `removing a shop from the list stops trusting it`() {
        val trusted = Shops.DEFAULT_NAMES - "Jomashop"
        assertFalse(ReputableSellers.evaluate(found("x", 1.0, seller = "Jomashop"), trusted).reputable)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = "My Local Jeweler"), trusted + "My Local Jeweler").reputable)
    }

    @Test
    fun `money formatting`() {
        assertEquals("$4,150", Money.format(4150.0, "USD"))
        assertEquals("$13.9k", Money.compact(13_850.0, "USD"))
        assertEquals("$12k", Money.compact(12_000.0, "USD"))
        assertEquals("$250k", Money.compact(250_400.0, "USD"))
        assertEquals("$4.2k", Money.compact(4_150.0, "USD"))
        assertEquals("€950", Money.compact(950.0, "EUR"))
    }
}
