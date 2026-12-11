package com.watchwatcher.app.widget

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.settings.AppPalette
import com.watchwatcher.app.data.settings.ColorStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The data an open widget follows, read from the app's real database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class WidgetDataTest {
    private val app = ApplicationProvider.getApplicationContext<WatchWatcherApp>()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
    }

    @Test
    fun `logging a wear changes what the open widget shows`() = runBlocking {
        val c = app.container
        val id = c.collection.save(CollectionItemEntity(brand = "Seiko", model = "SPB143"))
        // One collection, as an open widget has: it must update without being reloaded.
        val seen = Channel<WidgetContent>(Channel.UNLIMITED)
        val watching = launch(Dispatchers.Default) { WidgetData.contentFlow(c).collect { seen.send(it) } }
        val before = withTimeout(5_000) { seen.receiveUntil { it.suggestion?.itemId == id } }
        assertNull(before.wearing)

        c.collection.wearToday(id) // what "Wear today" does
        val after = withTimeout(5_000) { seen.receiveUntil { it.wearing != null } }
        watching.cancel()
        assertEquals(id, after.wearing?.itemId)
        assertNull(after.suggestion)
    }

    @Test
    fun `widgets follow the app's colors`() = runBlocking {
        val c = app.container
        val seen = Channel<WidgetState>(Channel.UNLIMITED)
        val watching = launch(Dispatchers.Default) { WidgetData.stateFlow(app, c).collect { seen.send(it) } }
        withTimeout(5_000) { seen.receive() }
        c.settings.setPalette(AppPalette.RACING_GREEN)
        c.settings.setColorStyle(ColorStyle.CALM)
        val after = withTimeout(5_000) { seen.receiveState { it.palette == AppPalette.RACING_GREEN && it.colorStyle == ColorStyle.CALM } }
        watching.cancel()
        assertEquals(AppPalette.RACING_GREEN, after.palette)
    }

    private suspend fun Channel<WidgetState>.receiveState(match: (WidgetState) -> Boolean): WidgetState {
        while (true) receive().let { if (match(it)) return it }
    }

    private suspend fun Channel<WidgetContent>.receiveUntil(match: (WidgetContent) -> Boolean): WidgetContent {
        while (true) receive().let { if (match(it)) return it }
    }
}
