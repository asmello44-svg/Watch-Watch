package com.watchwatcher.app

import androidx.annotation.VisibleForTesting
import java.net.URI

/**
 * What the Google Play version leaves out. The personal copies (debug and preview builds, installed
 * as a separate app) keep everything.
 */
object Features {
    /** Lets a test draw the Play version's screens from a debug build. */
    @VisibleForTesting
    @Volatile
    var playStoreOverride: Boolean? = null

    /** The Google Play version (`com.watchwatcher.app`) rather than a personal copy. */
    val playStore: Boolean get() = playStoreOverride ?: BuildConfig.PLAY_STORE

    /**
     * Sign in with Google and the Drive backup. Left out of the Play version until the app's Google
     * Cloud project is published for everyone (until then only listed test users can sign in, for a
     * week at a time). Collections are still kept on the phone and in Android's own backup.
     */
    val googleSignIn: Boolean get() = !playStore

    /**
     * Photos from brand, dealer and news websites. The Play version only shows photos stored on the
     * phone (the owner's own) until the sites give permission; watches show the app's drawn dial.
     */
    val webPhotos: Boolean get() = !playStore

    /** Google News search feeds, whose terms allow personal use only. Publishers' own feeds stay. */
    val googleNewsFeeds: Boolean get() = !playStore

    /** Video thumbnails that YouTube's API terms let apps show next to its results. */
    private val YOUTUBE_IMAGE_HOSTS = setOf("i.ytimg.com", "img.youtube.com")

    /** Whether the app may show [url]: always a photo on the phone, a web photo only where allowed. */
    fun photoAllowed(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val scheme = url.substringBefore(':', "").lowercase()
        if (scheme != "http" && scheme != "https") return true
        if (webPhotos) return true
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return false
        return host in YOUTUBE_IMAGE_HOSTS
    }

    /** [url] if the app may show it, otherwise null, so the screen shows its drawn stand-in. */
    fun shownPhoto(url: String?): String? = url?.takeIf { photoAllowed(it) }

    /** Said wherever the app names its sources: brands and shops own their names and pictures. */
    const val INDEPENDENCE_NOTE =
        "Watch-Watcher is independent and isn't affiliated with, or endorsed by, any watch brand, shop or publication. " +
            "Brand names, product photos, prices, reviews and news belong to their owners."
}
