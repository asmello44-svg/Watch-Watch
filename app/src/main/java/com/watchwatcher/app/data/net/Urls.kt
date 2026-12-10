package com.watchwatcher.app.data.net

import java.net.URI
import java.net.URLEncoder

/** Pure-JVM URL helpers (usable from unit tests, unlike android.net.Uri). */
object Urls {
    fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    fun host(url: String): String? = runCatching { URI(url.trim()).host }.getOrNull()?.removePrefix("www.")
}
