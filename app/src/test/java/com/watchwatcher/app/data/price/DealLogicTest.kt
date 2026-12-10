package com.watchwatcher.app.data.price

import com.watchwatcher.app.data.specs.Manufacturers
import com.watchwatcher.app.data.db.ConditionFilter
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `henne jewelers is a featured authorized dealer`() {
        val trusted = Shops.DEFAULT_NAMES
        assertTrue("Henne Jewelers" in trusted)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = "Henne Jewelers"), trusted).reputable)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = null, url = "https://www.hennejewelers.com/products/tudor-black-bay"), trusted).reputable)
        assertEquals(Shops.HENNE, Shops.match("Henne", null))
        assertTrue(Shops.HENNE.isAuthorizedFor("Rolex"))
        assertTrue(Shops.HENNE.isAuthorizedFor("TAG Heuer"))
        assertEquals(Shops.HENNE, Shops.forBrand("Tudor", trusted).first())
        val links = PriceRepository.shopLinks("Tudor", "Black Bay 58", "M79030N-0001", trusted)
        assertTrue(links.first { it.featured }.name == "Henne Jewelers")
        assertTrue(links.first { it.featured }.url.startsWith("https://www.hennejewelers.com/search?q="))
    }

    @Test
    fun `teddy baldassarre is a reputable authorized dealer`() {
        val trusted = Shops.DEFAULT_NAMES
        assertTrue("Teddy Baldassarre" in trusted)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = "Teddy Baldassarre"), trusted).reputable)
        assertTrue(ReputableSellers.evaluate(found("x", 1.0, seller = null, url = "https://teddybaldassarre.com/products/tudor-black-bay-58"), trusted).reputable)
        assertTrue(Shops.TEDDY_BALDASSARRE.isAuthorizedFor("Tudor"))
        assertTrue(Shops.TEDDY_BALDASSARRE.isAuthorizedFor("Nomos Glashutte"))
        // Henne stays the featured shop; Teddy Baldassarre comes next for brands it carries.
        assertEquals(listOf(Shops.HENNE, Shops.TEDDY_BALDASSARRE), Shops.forBrand("Tudor", trusted).take(2))
        assertEquals(Shops.TEDDY_BALDASSARRE, Shops.forBrand("Omega", trusted)[1])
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
