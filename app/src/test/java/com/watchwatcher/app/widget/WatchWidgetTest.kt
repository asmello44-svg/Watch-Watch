package com.watchwatcher.app.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.testing.unit.hasRunCallbackClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import androidx.glance.testing.unit.hasTextEqualTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.db.WearEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class WatchWidgetTest {
    private val today = 20_000L

    private val tudor = CollectionItemEntity(id = 1, brand = "Tudor", model = "Black Bay 58", status = OwnershipStatus.OWNED, addedAt = 1)
    private val omega = CollectionItemEntity(id = 2, brand = "Omega", model = "Speedmaster", status = OwnershipStatus.OWNED, addedAt = 2)
    private val seiko = CollectionItemEntity(id = 3, brand = "Seiko", model = "SPB143", status = OwnershipStatus.OWNED, addedAt = 3)
    private val wantedRolex = CollectionItemEntity(id = 10, brand = "Rolex", model = "Explorer", status = OwnershipStatus.WISHLIST)
    private val wantedGs = CollectionItemEntity(id = 11, brand = "Grand Seiko", model = "SBGA211", status = OwnershipStatus.WISHLIST)

    @Test
    fun `today's watch is shown once it's logged`() {
        val c = WidgetPicker.content(listOf(tudor, omega), listOf(WearEntity(1, 2, today)), emptyList(), emptyList(), today)
        assertEquals("Omega Speedmaster", c.wearing?.name)
        assertNull(c.suggestion)
    }

    @Test
    fun `otherwise it suggests a watch never worn, then the one worn longest ago`() {
        val wears = listOf(WearEntity(1, 1, today - 3), WearEntity(2, 2, today - 40), WearEntity(3, 1, today - 1))
        val neverWorn = WidgetPicker.content(listOf(tudor, omega, seiko), wears, emptyList(), emptyList(), today)
        assertEquals(3L, neverWorn.suggestion?.itemId)
        assertEquals("Not worn yet", neverWorn.suggestionReason)

        val longest = WidgetPicker.content(listOf(tudor, omega), wears, emptyList(), emptyList(), today)
        assertEquals(2L, longest.suggestion?.itemId)
        assertEquals("Last worn 40 days ago", longest.suggestionReason)
    }

    @Test
    fun `the best deal is the biggest sale, or a watch at its target price`() {
        val trackers = listOf(
            PriceTrackerEntity(id = 1, collectionItemId = 10, brand = "Rolex", model = "Explorer", query = "", targetPrice = 8000.0, lastBestPrice = 7900.0),
            PriceTrackerEntity(id = 2, collectionItemId = 11, brand = "Grand Seiko", model = "SBGA211", query = ""),
        )
        val offers = listOf(
            offer(trackerId = 2, price = 5100.0, original = 6000.0, seller = "Teddy Baldassarre"),
            offer(trackerId = 2, price = 4000.0, original = 6000.0, seller = "Somewhere", reputable = false),
        )
        val deal = WidgetPicker.bestDeal(listOf(wantedRolex, wantedGs), trackers, offers)!!
        assertEquals("Grand Seiko SBGA211", deal.name)
        assertEquals(15, deal.discountPercent)
        assertEquals("$5,100 at Teddy Baldassarre · Sale −15%", dealLine(deal))

        val targetOnly = WidgetPicker.bestDeal(listOf(wantedRolex), trackers, offers)!!
        assertEquals("$7,900 · At your target", dealLine(targetOnly))

        // Not on sale and above target: nothing to show.
        assertNull(WidgetPicker.bestDeal(listOf(wantedRolex), listOf(trackers[0].copy(lastBestPrice = 9000.0)), emptyList()))
    }

    @Test
    fun `Wanted prices list deals first, and the stats add up`() {
        val gold = CollectionItemEntity(id = 4, brand = "Cartier", model = "Santos", status = OwnershipStatus.OWNED, addedAt = 4, purchasePrice = 7000.0, estimatedValue = 7600.0)
        val steel = tudor.copy(purchasePrice = 3900.0)
        val nomos = CollectionItemEntity(id = 12, brand = "NOMOS", model = "Tangente", status = OwnershipStatus.WISHLIST, catalogId = "nomos-tangente")
        val trackers = listOf(
            PriceTrackerEntity(id = 1, collectionItemId = 10, brand = "Rolex", model = "Explorer", query = "", targetPrice = 8000.0, lastBestPrice = 7900.0),
            PriceTrackerEntity(id = 2, collectionItemId = 11, brand = "Grand Seiko", model = "SBGA211", query = ""),
            PriceTrackerEntity(id = 3, catalogId = "nomos-tangente", brand = "NOMOS", model = "Tangente", query = "", lastBestPrice = 2380.0),
        )
        val offers = listOf(offer(trackerId = 2, price = 5100.0, original = 6000.0, seller = "Teddy Baldassarre"))
        val wears = listOf(WearEntity(1, 1, today), WearEntity(2, 4, today), WearEntity(3, 1, today - 5), WearEntity(4, 1, today - 30))
        val c = WidgetPicker.content(
            listOf(steel, gold, wantedRolex, wantedGs, nomos), wears, trackers, offers, today,
            pictures = mapOf("nomos-tangente" to "https://example.com/tangente.png"), currency = "EUR",
        )

        // The sale, then the one at its target, then the rest by price.
        assertEquals(listOf("Grand Seiko SBGA211", "Rolex Explorer", "NOMOS Tangente"), c.prices.map { it.name })
        assertEquals(c.prices.first(), c.deal)
        assertEquals("https://example.com/tangente.png", c.prices.last().imageUrl)
        assertEquals(11L, c.prices.first().itemId)
        // Estimated value where known, else the price paid.
        assertEquals(11500.0, c.collectionValue!!, 0.01)
        assertEquals("EUR", c.currency)
        // Two days in the last 30 (today twice counts once); 30 days ago is outside.
        assertEquals(2, c.wornDays30)
        assertEquals("2 watches · €11,500 · worn 2 of 30 days", statsLine(c))
    }

    @Test
    fun `the 4x2 widget shows the suggestion with a wear today button, and the deal`() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(DpSize(320.dp, 180.dp))
        val state = WidgetState(
            WidgetContent(
                suggestion = WidgetWatch(3, "Seiko SPB143", "Seiko"),
                suggestionReason = "Not worn yet",
                deal = WidgetDeal("Grand Seiko SBGA211", 5100.0, "USD", "Teddy Baldassarre", 15, false, itemId = 11, brand = "Grand Seiko"),
                owned = 3,
                wanted = 1,
            ),
        )
        provideComposable { WidgetTheme(state) { WatchWidgetBody(state) } }

        onNode(hasText("Wear next")).assertExists()
        onNode(hasText("Seiko SPB143")).assertExists()
        onNode(hasText("Not worn yet")).assertExists()
        onNode(hasTextEqualTo("Wear")).assertExists()
        onNode(hasContentDescription("Wear today")).assert(
            hasRunCallbackClickAction<WearTodayAction>(actionParametersOf(WearTodayAction.ItemKey to 3L)),
        )
        onNode(hasText("Best deal on your Wanted list")).assertExists()
        onNode(hasText("Grand Seiko SBGA211")).assertExists()
        onNode(hasText("$5,100 · Teddy Baldassarre")).assertExists()
        onNode(hasText("−15%")).assertExists()
    }

    @Test
    fun `a one-row widget keeps just today's watch and a check`() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(DpSize(260.dp, 60.dp))
        val state = WidgetData.sample
        provideComposable { WidgetTheme(state) { WatchWidgetBody(state) } }

        onNode(hasText("Tudor Black Bay 58")).assertExists()
        onNode(hasContentDescription("Wear today")).assertExists()
        onAllNodes(hasText("Grand Seiko SBGA211 \"Snowflake\"")).assertCountEquals(0)
    }

    @Test
    fun `a tall widget adds the Wanted list and collection stats`() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(DpSize(320.dp, 420.dp))
        val state = WidgetData.sample
        provideComposable { WidgetTheme(state) { WatchWidgetBody(state) } }

        onNode(hasText("Watch-Watcher")).assertExists()
        onNode(hasText("2 deals")).assertExists()
        onNode(hasText("Your Wanted list")).assertExists()
        onNode(hasText("Grand Seiko SBGA211 \"Snowflake\"")).assertExists()
        onNode(hasText("Rolex Explorer 40")).assertExists()
        onNode(hasText("NOMOS Tangente 38")).assertExists()
        onNode(hasText("6 watches · $28,450 · worn 21 of 30 days")).assertExists()
    }

    @Test
    fun `an empty collection gets a nudge instead`() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(DpSize(320.dp, 180.dp))
        val state = WidgetState(WidgetContent())
        provideComposable { WidgetTheme(state) { WatchWidgetBody(state) } }
        onNode(hasText("Add a watch to your collection to log what you wear.")).assertExists()
        onNode(hasText("Add watches to Wanted to follow their prices.")).assertExists()
    }

    @Test
    fun `today's watch widget has a photo tile, a square and a wide card`() {
        val wear = hasRunCallbackClickAction<WearTodayAction>(actionParametersOf(WearTodayAction.ItemKey to 0L))
        runGlanceAppWidgetUnitTest {
            setContext(ApplicationProvider.getApplicationContext())
            setAppWidgetSize(DpSize(80.dp, 80.dp))
            provideComposable { WidgetTheme(WidgetData.sample) { TodayWidgetBody(WidgetData.sample) } }
            onNode(hasContentDescription("Tudor Black Bay 58")).assertExists()
            onNode(wear).assertExists()
        }
        runGlanceAppWidgetUnitTest {
            setContext(ApplicationProvider.getApplicationContext())
            setAppWidgetSize(DpSize(160.dp, 160.dp))
            provideComposable { WidgetTheme(WidgetData.sample) { TodayWidgetBody(WidgetData.sample) } }
            onNode(hasText("Wear next")).assertExists()
            onNode(hasText("Tudor Black Bay 58")).assertExists()
            onNode(wear).assertExists()
        }
        runGlanceAppWidgetUnitTest {
            setContext(ApplicationProvider.getApplicationContext())
            setAppWidgetSize(DpSize(300.dp, 150.dp))
            provideComposable { WidgetTheme(WidgetData.sample) { TodayWidgetBody(WidgetData.sample) } }
            onNode(hasText("Last worn 12 days ago")).assertExists()
            onNode(hasText("Wear today")).assertExists()
            onNode(wear).assertExists()
        }
    }

    @Test
    fun `today's watch shows when it's already logged`() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(DpSize(300.dp, 150.dp))
        val state = WidgetState(WidgetContent(wearing = WidgetWatch(1, "Omega Speedmaster", "Omega"), owned = 2))
        provideComposable { WidgetTheme(state) { TodayWidgetBody(state) } }
        onNode(hasText("On your wrist today")).assertExists()
        onNode(hasText("Logged today")).assertExists()
        onAllNodes(hasText("Wear today")).assertCountEquals(0)
    }

    @Test
    fun `the deals widget lists Wanted prices, and narrows to the best one`() {
        val state = WidgetData.sample.copy(
            content = WidgetData.sample.content.copy(prices = WidgetData.sample.content.prices.mapIndexed { i, d -> d.copy(itemId = 20L + i) }),
        )
        runGlanceAppWidgetUnitTest {
            setContext(ApplicationProvider.getApplicationContext())
            setAppWidgetSize(DpSize(300.dp, 320.dp))
            provideComposable { WidgetTheme(state) { DealsWidgetBody(state) } }
            onNode(hasText("Wanted")).assertExists()
            onNode(hasText("2 deals")).assertExists()
            onNode(hasText("Rolex Explorer 40")).assertExists()
            onNode(hasText("NOMOS Tangente 38")).assertExists()
            onNode(hasText("$2,380 · Louis Anthony Jewelers")).assertExists()
            onNode(hasText("Target")).assertExists()
        }
        runGlanceAppWidgetUnitTest {
            setContext(ApplicationProvider.getApplicationContext())
            setAppWidgetSize(DpSize(150.dp, 140.dp))
            provideComposable { WidgetTheme(state) { DealsWidgetBody(state) } }
            onNode(hasText("Grand Seiko SBGA211 \"Snowflake\"")).assertExists()
            onAllNodes(hasText("Rolex Explorer 40")).assertCountEquals(0)
        }
        runGlanceAppWidgetUnitTest {
            setContext(ApplicationProvider.getApplicationContext())
            setAppWidgetSize(DpSize(300.dp, 200.dp))
            val empty = WidgetState(WidgetContent(wanted = 2))
            provideComposable { WidgetTheme(empty) { DealsWidgetBody(empty) } }
            onNode(hasText("No prices found yet for your Wanted watches.")).assertExists()
        }
    }

    @Test
    fun `the empty deals message tells no sales apart from no prices yet`() {
        assertEquals("Add watches to Wanted to follow their prices.", noPricesText(WidgetContent()))
        assertEquals("No prices found yet for your Wanted watches.", noPricesText(WidgetContent(wanted = 3)))
        val quiet = WidgetContent(wanted = 3, prices = listOf(WidgetDeal("Tudor Black Bay 58", 4400.0, "USD", "Henne Jewelers", null, false)))
        assertEquals("No sales on your Wanted list right now.", noPricesText(quiet))
    }

    @Test
    fun `the largest widget loads a picture for every watch it can show`() {
        val prices = (1..8).map { WidgetDeal("Watch $it", 1000.0, "USD", null, null, false, imageUrl = "https://example.com/$it.jpg") }
        val content = WidgetContent(
            wearing = WidgetWatch(1, "Wearing", "Rolex", "https://example.com/wearing.jpg"),
            suggestion = WidgetWatch(2, "Suggestion", "Omega", "https://example.com/suggestion.jpg"),
            prices = prices,
        )
        assertTrue(content.imageUrls.size <= WidgetImages.MAX_PICTURES)
    }

    private fun offer(trackerId: Long, price: Double, original: Double?, seller: String, reputable: Boolean = true) = PriceOfferEntity(
        trackerId = trackerId, sourceId = "shop", sourceName = seller, seller = seller, title = "", price = price,
        originalPrice = original, currency = "USD", url = "https://example.com", reputable = reputable,
    )
}
