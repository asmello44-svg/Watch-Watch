package com.watchwatcher.app.ui

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.video.CreatorVideo
import com.watchwatcher.app.data.video.VideoShelf
import com.watchwatcher.app.ui.news.VideoSort
import com.watchwatcher.app.ui.news.VideosUiState
import com.watchwatcher.app.ui.news.VideosViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The two shelves of videos load on their own, so neither waits forever for the other. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class VideosViewModelTest {
    private val app get() = ApplicationProvider.getApplicationContext<WatchWatcherApp>()
    private val dir get() = File(app.cacheDir, "videos")
    private lateinit var watching: CoroutineScope

    @Before
    fun setUp() = runBlocking {
        app.container.settings.setYoutubeApiKey("")
        watching = CoroutineScope(Dispatchers.Default)
        dir.mkdirs()
        fun shelf(name: String, id: String) =
            File(dir, name).writeText(Http.json.encodeToString(VideoShelf.serializer(), VideoShelf(System.currentTimeMillis(), listOf(CreatorVideo(id, "A $id video", "Ann", views = 5)))))
        shelf("latest.json", "new")
        shelf("all-time.json", "best")
    }

    @After
    fun tearDown() = runBlocking {
        watching.cancel()
        app.container.settings.setYoutubeApiKey("")
        dir.deleteRecursively()
        Unit
    }

    private fun VideosViewModel.waitFor(what: String, check: (VideosUiState) -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!check(state.value)) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertTrue("$what: ${state.value}", System.currentTimeMillis() < end)
            Thread.sleep(10)
        }
    }

    @Test
    fun `both shelves arrive when all-time hits are chosen while the newest are still loading`() {
        runBlocking { app.container.settings.setYoutubeApiKey("key") }
        val vm = VideosViewModel(app.container)
        watching.launch { vm.state.collect {} }
        vm.show()
        vm.setSort(VideoSort.ALL_TIME)
        vm.waitFor("all-time hits") { s -> s.videos.map { it.id } == listOf("best") }
        vm.setSort(VideoSort.POPULAR)
        vm.waitFor("the newest") { s -> s.videos.map { it.id } == listOf("new") && !s.loading }
        assertEquals(null, vm.state.value.problem)
    }

    @Test
    fun `all-time hits load once the key they need is added`() {
        val vm = VideosViewModel(app.container)
        watching.launch { vm.state.collect {} }
        vm.show()
        vm.setSort(VideoSort.ALL_TIME)
        vm.waitFor("the card asking for a key") { it.choices.sort == VideoSort.ALL_TIME && !it.hasKey }
        runBlocking { app.container.settings.setYoutubeApiKey("key") }
        vm.waitFor("all-time hits") { s -> s.hasKey && s.videos.map { it.id } == listOf("best") }
    }
}
