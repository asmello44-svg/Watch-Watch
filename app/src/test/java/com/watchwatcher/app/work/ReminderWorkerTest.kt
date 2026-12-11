package com.watchwatcher.app.work

import android.Manifest
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.collection.CalendarDates
import com.watchwatcher.app.data.db.CollectionItemEntity
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The weekly reminder check, run as WorkManager runs it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class ReminderWorkerTest {
    private val app = ApplicationProvider.getApplicationContext<WatchWatcherApp>()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
    }

    @Test
    fun `a warranty reminder that couldn't be shown is tried again, then shown once`() = runBlocking {
        val c = app.container
        val until = CalendarDates.millisOf(LocalDate.now().plusDays(10))
        val id = c.collection.save(CollectionItemEntity(brand = "Cartier", model = "Santos", warrantyUntil = until))
        val key = "$id:$until"
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        val worker = { TestListenableWorkerBuilder<ReminderWorker>(app).build() }

        // Notifications not allowed yet: nothing is shown, and nothing is marked as announced.
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertTrue(notifications.allNotifications.isEmpty())
        assertEquals(setOf(key), c.settings.newWarrantyNotices(setOf(key)))

        // Allowed: the reminder is shown, and only once.
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        worker().doWork()
        assertEquals(1, notifications.allNotifications.size)
        assertTrue(notifications.allNotifications.single().extras.getString("android.title").orEmpty().startsWith("Warranty ending"))
        assertEquals(emptySet<String>(), c.settings.newWarrantyNotices(setOf(key)))
        app.getSystemService(NotificationManager::class.java).cancelAll()
        worker().doWork()
        assertTrue(notifications.allNotifications.isEmpty())
    }
}
