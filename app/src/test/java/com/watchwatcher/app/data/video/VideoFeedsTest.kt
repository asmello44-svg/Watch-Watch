package com.watchwatcher.app.data.video

import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.ui.news.VideoChoices
import com.watchwatcher.app.ui.news.VideoSort
import com.watchwatcher.app.ui.news.VideosViewModel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VideoFeedsTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var server: MockWebServer
    private var down = emptySet<String>()
    private var clock = 1_800_000_000_000

    private fun entry(id: String, title: String, views: Int, link: String = "https://www.youtube.com/watch?v=$id") = """
        <entry><id>yt:video:$id</id><yt:videoId>$id</yt:videoId><title>$title</title>
        <link rel="alternate" href="$link"/><author><name>Someone</name></author>
        <published>2026-12-0${views % 9 + 1}T10:00:00+00:00</published>
        <media:group><media:title>$title</media:title><media:thumbnail url="https://i1.ytimg.com/vi/$id/hqdefault.jpg" width="480" height="360"/>
        <media:community><media:starRating count="10" average="5.00"/><media:statistics views="$views"/></media:community></media:group></entry>"""

    private fun feed(vararg entries: String) = """<?xml version="1.0" encoding="UTF-8"?>
        <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/" xmlns="http://www.w3.org/2005/Atom">
        <title>Channel</title>${entries.joinToString("")}</feed>"""

    @Before
    fun setUp() {
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    val channel = path.substringAfterLast('/')
                    return when {
                        channel in down -> MockResponse().setResponseCode(503)
                        path.startsWith("/api/search") -> MockResponse().setBody("""{"items":[{"id":{"videoId":"ccccccccccc"},"snippet":{"title":"The Rolex story &amp; more","publishedAt":"2020-01-01T00:00:00Z"}}]}""")
                        path.startsWith("/api/videos") -> MockResponse().setBody("""{"items":[{"id":"ccccccccccc","statistics":{"viewCount":"1234567"}}]}""")
                        path.startsWith("/a") -> MockResponse().setBody(feed(entry("aaaaaaaaaaa", "Omega Speedmaster Review &amp; Unboxing", 5000), entry("sssssssssss", "Quick one", 99, "https://www.youtube.com/shorts/sssssssssss")))
                        path.startsWith("/b") -> MockResponse().setBody(feed(entry("bbbbbbbbbbb", "How a mechanical watch works", 90000), entry("hhhhhhhhhhh", "Reacting to HODINKEE", 7)))
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start()
        }
    }

    @After fun tearDown() = server.shutdown()

    private fun feeds() = VideoFeeds(
        Http(OkHttpClient.Builder().proxy(java.net.Proxy.NO_PROXY).build()), folder.root, listOf(Creator("Ann", "a"), Creator("Bob", "b")), { clock },
        api = server.url("/api").toString(), feedUrl = { server.url("/${it.channelId}").toString() },
    )

    @Test
    fun `reads a channel's videos and leaves out shorts and excluded sources`() = runBlocking {
        val videos = feeds().latest().videos.associateBy { it.id }
        assertEquals(setOf("aaaaaaaaaaa", "bbbbbbbbbbb"), videos.keys)
        val review = videos.getValue("aaaaaaaaaaa")
        assertEquals("Omega Speedmaster Review & Unboxing", review.title)
        assertEquals("Ann", review.creator)
        assertEquals(5000, review.views)
        assertTrue(review.publishedAt > 1_790_000_000_000)
        assertEquals(VideoTopic.REVIEW, review.topic)
        assertEquals(VideoTopic.LEARN, videos.getValue("bbbbbbbbbbb").topic)
        assertEquals(VideoTopic.STORY, VideoTopic.of("A day at the auction"))
    }

    @Test
    fun `keeps what it had when a channel or the network is down, and isn't loaded again too soon`() = runBlocking {
        feeds().latest()
        val asked = server.requestCount
        assertEquals(2, feeds().latest().videos.size)
        assertEquals("fresh videos aren't fetched again", asked, server.requestCount)
        down = setOf("a")
        clock += 5 * 3_600_000
        assertEquals("the channel that's down keeps its videos", 2, feeds().latest().videos.size)
        down = setOf("a", "b")
        try {
            feeds().latest(force = true)
            fail("should say YouTube can't be reached")
        } catch (_: Exception) {
        }
        assertEquals(2, feeds().saved().videos.size)
    }

    @Test
    fun `all-time hits come with their view counts`() = runBlocking {
        val hit = feeds().allTime("key").videos.single()
        assertEquals("The Rolex story & more", hit.title)
        assertEquals(1_234_567, hit.views)
        assertEquals("1.2M views", VideosViewModel.views(hit.views))

        val asked = server.requestCount
        clock += 3_600_000
        feeds().allTime("key", force = true)
        assertEquals("pulling to refresh doesn't use up the key", asked, server.requestCount)
        clock += 30 * 3_600_000L
        feeds().allTime("key", force = true)
        assertTrue(server.requestCount > asked)
    }

    @Test
    fun `one big channel doesn't crowd out the others`() {
        val big = List(20) { CreatorVideo("b$it", "Big $it", "Big", views = 1_000_000L - it) }
        val small = List(3) { CreatorVideo("s$it", "Small Tudor $it", "Small", publishedAt = it.toLong(), views = 100L - it) }
        val mixed = VideosViewModel.choose(big + small, VideoChoices())
        assertEquals(listOf("Big", "Big", "Big", "Big", "Small", "Small", "Small", "Big"), mixed.take(8).map { it.creator })
        assertEquals(23, mixed.size)
        assertEquals(listOf("s2", "s1", "s0"), VideosViewModel.choose(small, VideoChoices(VideoSort.NEWEST)).map { it.id })
        assertEquals(3, VideosViewModel.choose(big + small, VideoChoices(query = "tudor small")).size)
        assertEquals(20, VideosViewModel.choose(big + small, VideoChoices(creator = "Big")).size)
    }

    @Test
    fun `every creator is a real channel, once`() {
        Creators.ALL.forEach { assertTrue(it.name, Regex("UC[A-Za-z0-9_-]{22}").matches(it.channelId)) }
        assertEquals(Creators.ALL.size, Creators.ALL.map { it.channelId }.toSet().size)
        assertTrue(Creators.ALL.none { com.watchwatcher.app.data.ExcludedSources.matches(it.name) })
    }
}
