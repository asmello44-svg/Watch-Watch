package com.watchwatcher.app.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceTheme
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.testing.unit.hasRunCallbackClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceOfferEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.db.WearEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun `the widget shows the suggestion with a wear today button, and the deal`() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(DpSize(320.dp, 180.dp))
        val content = WidgetContent(
            suggestion = WidgetWatch(3, "Seiko SPB143"),
            suggestionReason = "Not worn yet",
            deal = WidgetDeal("Grand Seiko SBGA211", 5100.0, "USD", "Teddy Baldassarre", 15, false),
            owned = 3,
            wanted = 1,
        )
        provideComposable { GlanceTheme { WidgetBody(content) } }

        onNode(hasText("Seiko SPB143")).assertExists()
        onNode(hasText("Not worn yet")).assertExists()
        onNode(hasText("Wear today")).assert(
            hasRunCallbackClickAction<WearTodayAction>(actionParametersOf(WearTodayAction.ItemKey to 3L)),
        )
        onNode(hasText("$5,100 at Teddy Baldassarre · Sale −15%")).assertExists()
    }

    @Test
    fun `an empty collection gets a nudge instead`() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        provideComposable { GlanceTheme { WidgetBody(WidgetContent()) } }
        onNode(hasText("Add a watch to your collection to log what you wear.")).assertExists()
        onNode(hasText("Add watches to Wanted to follow their prices.")).assertExists()
    }

    private fun offer(trackerId: Long, price: Double, original: Double?, seller: String, reputable: Boolean = true) = PriceOfferEntity(
        trackerId = trackerId, sourceId = "shop", sourceName = seller, seller = seller, title = "", price = price,
        originalPrice = original, currency = "USD", url = "https://example.com", reputable = reputable,
    )
}
