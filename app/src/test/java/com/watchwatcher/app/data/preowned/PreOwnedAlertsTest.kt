package com.watchwatcher.app.data.preowned

import android.Manifest
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.notifications.DeepLink
import com.watchwatcher.app.notifications.Notifier
import com.watchwatcher.app.work.PreOwnedWorker
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Alerts for watches on the Wanted list that Analog:Shift has in stock. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class PreOwnedAlertsTest {
    private val app = ApplicationProvider.getApplicationContext<WatchWatcherApp>()
    private val settings get() = app.container.settings
    private val notifications get() = shadowOf(app.getSystemService(NotificationManager::class.java))

    private var items = listOf(wish("Tudor", "Black Bay Pro", "M79470-0001"), wish("A. Lange & Söhne", "Lange 1", "191.032"))
    private var stock = listOf(used(1, "Patek Philippe", "Aquanaut", "5167A-001"), used(2, "Tudor", "Black Bay Pro 'Opaline Dial'", "79470"))
    private var asked = 0
    private var allowed = true
    private val announced = mutableListOf<List<Long>>()

    private val alerts = PreOwnedAlerts(
        settings, { items }, { asked++; PreOwnedStock(1, "USD", stock) },
        { watches, _ -> if (allowed) announced += watches.map { it.id }; allowed },
    )

    @Before
    fun setUp(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        reset()
    }

    @After fun tearDown() = runBlocking { reset() }

    /** Settings outlive a test in the same JVM. */
    private suspend fun reset() {
        settings.setNotifyPreOwned(true)
        settings.resetShops()
        settings.recordPreOwnedNotices(inStock = emptySet(), announced = emptySet())
    }

    private fun wish(brand: String, model: String, reference: String, status: OwnershipStatus = OwnershipStatus.WISHLIST) =
        CollectionItemEntity(brand = brand, model = model, reference = reference, status = status)

    private fun used(id: Long, brand: String, name: String, reference: String = "") =
        PreOwnedWatch(id, brand, name, 4_250.0, url = "https://www.analogshift.com/products/w$id", listedAt = id, reference = reference)

    @Test
    fun `a wanted watch is announced once, however long it stays in the shop`() = runBlocking {
        alerts.check()
        assertEquals(listOf(listOf(2L)), announced)
        alerts.check()
        assertEquals("already announced", 1, announced.size)
        // Another one arrives: only that one is news.
        stock = stock + used(3, "Tudor", "Black Bay Pro", "M79470-0001")
        alerts.check()
        assertEquals(listOf(listOf(2L), listOf(3L)), announced)
        // The first is sold and a different piece takes its place later.
        stock = listOf(used(3, "Tudor", "Black Bay Pro", "M79470-0001"))
        alerts.check()
        stock = stock + used(4, "Tudor", "Black Bay Pro")
        alerts.check()
        assertEquals(listOf(listOf(2L), listOf(3L), listOf(4L)), announced)
    }

    @Test
    fun `an alert that couldn't be shown is tried again`() = runBlocking {
        allowed = false
        alerts.check()
        assertTrue(announced.isEmpty())
        allowed = true
        alerts.check()
        assertEquals(listOf(listOf(2L)), announced)
    }

    @Test
    fun `an empty answer from the shop doesn't make everything new again`() = runBlocking {
        alerts.check()
        val full = stock
        stock = emptyList()
        alerts.check()
        stock = full
        alerts.check()
        assertEquals(1, announced.size)
    }

    @Test
    fun `the shop isn't asked when there's nothing to look for`() = runBlocking {
        settings.setNotifyPreOwned(false)
        alerts.check()
        settings.setNotifyPreOwned(true)
        settings.setTrustedSellers(Shops.DEFAULT_NAMES - Shops.ANALOG_SHIFT.name)
        alerts.check()
        settings.resetShops()
        items = listOf(wish("Tudor", "Black Bay Pro", "79470", OwnershipStatus.OWNED), wish("Tudor", "Black Bay Pro", "79470", OwnershipStatus.SOLD))
        alerts.check()
        assertEquals(0, asked)
        assertTrue(announced.isEmpty())
    }

    @Test
    fun `a listing picked in the shop itself is not news`() = runBlocking {
        settings.markPreOwnedKnown(2)
        alerts.check()
        assertTrue(announced.isEmpty())
    }

    @Test
    fun `another dial of the wanted model isn't the wanted watch`() = runBlocking {
        stock = listOf(used(6, "Tudor", "Black Bay Pro 'Opaline Dial'", "M79470-0004"))
        alerts.check()
        assertTrue(announced.isEmpty())
    }

    @Test
    fun `a model number tells models of one family apart`() {
        fun found(name: String) = PreOwnedAlerts.wantedIn(listOf(used(9, "A. Lange & Söhne", name)), listOf(PreOwnedAlerts.Wish("A. Lange & Söhne", "Lange 1", "191.032"))).isNotEmpty()
        assertTrue(found("Lange 1 Moonphase"))
        assertFalse(found("Lange 1815 Flyback Chronograph"))
    }

    @Test
    fun `a backup from before Bezel doesn't bring back the old first choice`() = runBlocking {
        val now = settings.backupSettings()
        settings.restoreSettings(now.copy(preferredPreOwned = "Analog:Shift", knownShops = now.knownShops - "Bezel"))
        assertEquals("Bezel", settings.current().preOwnedDealer)
        // One the user picked with Bezel on offer is kept.
        settings.restoreSettings(now.copy(preferredPreOwned = "Analog:Shift"))
        assertEquals("Analog:Shift", settings.current().preOwnedDealer)
        settings.setPreferredPreOwned("Bezel")
    }

    @Test
    fun `the choice is part of a backup, and older backups leave it alone`() = runBlocking {
        settings.setNotifyPreOwned(false)
        val backup = settings.backupSettings()
        assertEquals(false, backup.notifyPreOwned)
        settings.setNotifyPreOwned(true)
        settings.restoreSettings(backup.copy(notifyPreOwned = null))
        assertTrue(settings.current().notifyPreOwned)
        settings.restoreSettings(backup)
        assertFalse(settings.current().notifyPreOwned)
    }

    @Test
    fun `one watch opens its page, several open the Pre-owned section`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifier = app.container.notifier
        fun link(n: android.app.Notification) = DeepLink.decode(shadowOf(n.contentIntent).savedIntent.getStringExtra(DeepLink.EXTRA))

        assertTrue(notifier.preOwnedArrivals(listOf(stock[1]), "USD"))
        val one = notifications.allNotifications.single()
        assertEquals("On your Wanted list: Tudor Black Bay Pro 'Opaline Dial'", one.extras.getString("android.title"))
        assertEquals("\$4,250 · pre-owned at Analog:Shift · Ref. 79470", one.extras.getCharSequence("android.text").toString())
        assertEquals(DeepLink.Url(stock[1].url), link(one))
        assertEquals(listOf("See it", "Pre-owned in the app"), one.actions.map { it.title.toString() })
        assertEquals(Notifier.CHANNEL_PRE_OWNED, one.channelId)
        app.getSystemService(NotificationManager::class.java).cancelAll()

        // No reference stated: it was recognised by name, so the alert says to check.
        assertTrue(notifier.preOwnedArrivals(listOf(used(5, "Tudor", "Black Bay Pro")), "USD"))
        assertTrue(notifications.allNotifications.single().extras.getCharSequence("android.text").toString().endsWith("check the reference before you buy"))
        app.getSystemService(NotificationManager::class.java).cancelAll()

        assertTrue(notifier.preOwnedArrivals(stock, "USD"))
        val several = notifications.allNotifications.single()
        assertEquals("2 watches from your Wanted list, pre-owned", several.extras.getString("android.title"))
        assertEquals(DeepLink.PreOwned, link(several))
        assertFalse(notifier.preOwnedArrivals(emptyList(), "USD"))
    }

    @Test
    fun `the background check reads the shop's stock and notifies`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val c = app.container
        c.collection.save(items.first())
        // Read an hour ago, so the check uses it instead of asking the shop again.
        val saved = File(app.cacheDir, "pre-owned.json")
        saved.writeText(Http.json.encodeToString(PreOwnedStock.serializer(), PreOwnedStock(System.currentTimeMillis() - 3_600_000, "USD", stock)))
        val result = TestListenableWorkerBuilder<PreOwnedWorker>(app).build().doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals("On your Wanted list: Tudor Black Bay Pro 'Opaline Dial'", notifications.allNotifications.single().extras.getString("android.title"))
        saved.delete()
        Unit
    }

    @Test
    fun `a shop that can't be reached is reported, so the check runs again later`() = runBlocking {
        val offline = PreOwnedAlerts(settings, { items }, { throw IOException("offline") }, { _, _ -> true })
        try {
            offline.check()
            fail("the failure should reach the worker")
        } catch (_: IOException) {
        }
    }
}
