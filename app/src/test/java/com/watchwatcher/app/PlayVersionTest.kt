package com.watchwatcher.app

import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.news.NewsFeeds
import com.watchwatcher.app.ui.settings.OpenSourceLibrary
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What the Google Play version leaves out, and what every version must not ship. */
class PlayVersionTest {

    @After
    fun personalAgain() {
        Features.playStoreOverride = null
    }

    @Test
    fun `the Play version shows only the owner's photos and YouTube thumbnails`() {
        Features.playStoreOverride = true
        assertFalse(Features.googleSignIn)
        assertFalse(Features.photoAllowed("https://cdn.shopify.com/s/files/1/watch.jpg"))
        assertFalse(Features.photoAllowed("http://www.example-dealer.com/watch.png"))
        assertNull(Features.shownPhoto("https://www.grand-seiko.com/us-en/watch.png"))
        assertTrue(Features.photoAllowed("https://i.ytimg.com/vi/abc/hqdefault.jpg"))
        assertTrue(Features.photoAllowed("content://media/picker/0/com.android.providers.media.photopicker/media/12"))
        assertTrue(Features.photoAllowed("file:///data/user/0/com.watchwatcher.app/files/photos/1.jpg"))
        assertFalse(Features.photoAllowed(null))
        assertFalse(Features.photoAllowed(""))
    }

    @Test
    fun `the personal copy keeps web photos and Google sign-in`() {
        Features.playStoreOverride = false
        assertTrue(Features.googleSignIn)
        assertTrue(Features.photoAllowed("https://cdn.shopify.com/s/files/1/watch.jpg"))
        assertEquals("https://cdn.shopify.com/a.jpg", Features.shownPhoto("https://cdn.shopify.com/a.jpg"))
    }

    @Test
    fun `the Play version reads publishers' own feeds and no Google News searches`() {
        Features.playStoreOverride = false
        assertTrue(NewsFeeds.defaults.any { NewsFeeds.isGoogleNews(it.url) })
        Features.playStoreOverride = true
        val feeds = NewsFeeds.defaults
        assertTrue(feeds.none { NewsFeeds.isGoogleNews(it.url) })
        assertTrue(feeds.map { it.id }.containsAll(listOf("fratello", "monochrome", "wornandwound", "timeandtide", "teddybaldassarre")))
    }

    @Test
    fun `the watch database carries no brand marketing text`() {
        val root = Http.json.parseToJsonElement(File("../catalog/watches.json").readText()).jsonObject
        val watches = root["watches"]!!.jsonArray.map { it.jsonObject }
        // Only the short summaries written for the original watch list remain.
        val described = watches.filter { it["description"] != null }
        assertTrue(described.all { it.containsKey("id") })
        assertTrue(described.all { (it["description"]!!.jsonPrimitive.content.length) <= 160 })
        assertEquals(File("../catalog/watches.json").readText(), File("src/main/assets/catalog/watches.json").readText())
        assertTrue(watches.count { it.str("description") == null } > 2_000)
    }

    @Test
    fun `the open-source notices list the libraries and their licenses`() {
        val libraries = Http.json.decodeFromString(
            ListSerializer(OpenSourceLibrary.serializer()),
            File("src/main/assets/licenses/libraries.json").readText(),
        )
        assertTrue(libraries.size > 100)
        val byArtifact = libraries.associateBy { it.artifact }
        assertEquals("Apache License 2.0", byArtifact["com.squareup.okhttp3:okhttp"]?.license)
        assertEquals("Apache License 2.0", byArtifact["io.coil-kt.coil3:coil-core"]?.license)
        val jsoup = byArtifact["org.jsoup:jsoup"]!!
        assertEquals("MIT License", jsoup.license)
        assertTrue(jsoup.notices.single().contains("Jonathan Hedley"))
        assertTrue(File("src/main/assets/licenses/apache-2.0.txt").readText().contains("Version 2.0, January 2004"))
    }

    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.content
}
