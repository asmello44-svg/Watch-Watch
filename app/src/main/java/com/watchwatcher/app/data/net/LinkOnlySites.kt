package com.watchwatcher.app.data.net

import java.io.IOException

/**
 * Sites whose terms don't let apps read their pages. Watch-Watcher links to them, so the user can look
 * around in the browser or the site's own app, and never fetches anything from them itself.
 */
object LinkOnlySites {
    private val NAMES = mapOf("getbezel.com" to "Bezel")

    /** The site's name when [url] is on one of them. */
    fun nameFor(url: String): String? {
        val host = Urls.host(if ("://" in url) url else "https://$url") ?: return null
        return NAMES.entries.firstOrNull { Urls.isOnSite(host, it.key) }?.value
    }

    fun message(name: String): String = "$name doesn't let apps read its pages. Open it in your browser instead."
}

class LinkOnlyException(name: String) : IOException(LinkOnlySites.message(name))
