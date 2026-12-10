package com.watchwatcher.app.data.net

import java.net.URI
import java.net.URLEncoder

/** Pure-JVM URL helpers (usable from unit tests, unlike android.net.Uri). */
object Urls {
    fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    fun host(url: String): String? = runCatching { URI(url.trim()).host }.getOrNull()?.removePrefix("www.")

    /**
     * True when [host] is [domain] or one of its subdomains. A lookalike that merely ends with the same
     * letters (cheaprolex.com for rolex.com) is a different site.
     */
    fun isOnSite(host: String?, domain: String): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase().trimEnd('.').removePrefix("www.")
        val d = domain.trim().lowercase().removePrefix("https://").removePrefix("http://").trimEnd('/').removePrefix("www.")
        return d.isNotEmpty() && (h == d || h.endsWith(".$d"))
    }
}
