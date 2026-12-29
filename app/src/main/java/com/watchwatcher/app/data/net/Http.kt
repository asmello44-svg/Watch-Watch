package com.watchwatcher.app.data.net

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpException(val code: Int, message: String) : IOException(message)

/**
 * Thin coroutine wrapper around OkHttp shared by every online source.
 *
 * Every request names the app in its User-Agent, pictures included. A site that refuses
 * apps is left alone: its source just shows nothing. Sites on [LinkOnlySites] are never asked at all.
 */
class Http(val client: OkHttpClient) {

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Long = DEFAULT_MAX_BYTES,
    ): String = fetch(url, headers, maxBytes).body

    /** A response body with the headers it came with. */
    class Fetched(val body: String, val headers: Headers)

    /** Like [get], when the response headers matter too. */
    suspend fun fetch(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Long = DEFAULT_MAX_BYTES,
    ): Fetched = withContext(Dispatchers.IO) {
        LinkOnlySites.nameFor(url)?.let { throw LinkOnlyException(it) }
        val request = Request.Builder().url(url).apply {
            header("User-Agent", APP_UA)
            header("Accept-Language", "en-US,en;q=0.9")
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        client.newCall(request).await().use { response -> Fetched(response.readBody(url, maxBytes), response.headers) }
    }

    suspend fun execute(request: Request, maxBytes: Long = DEFAULT_MAX_BYTES): String =
        withContext(Dispatchers.IO) {
            client.newCall(request).await().use { it.readBody(request.url.toString(), maxBytes) }
        }

    private fun Response.readBody(url: String, maxBytes: Long): String {
        if (!isSuccessful) throw HttpException(code, "HTTP $code for $url")
        val source = body.source()
        val raw = if (url.endsWith(".gz")) {
            GZIPInputStream(source.inputStream()).use { input ->
                input.readNBytesCompat(maxBytes.toInt())
            }
        } else {
            source.request(maxBytes)
            val size = minOf(source.buffer.size, maxBytes)
            source.buffer.readByteArray(size)
        }
        val charset = body.contentType()?.charset() ?: Charsets.UTF_8
        return String(raw, charset)
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - total))
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 6L * 1024 * 1024
        const val APP_UA = "Watch-Watcher/1.0 (Android app)"

        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            explicitNulls = false
        }

        fun buildClient(cacheDir: File?): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            // Picture downloads (Coil) don't set a User-Agent of their own: name the app there too.
            .addInterceptor { chain ->
                val request = chain.request()
                chain.proceed(if (request.header("User-Agent") == null) request.newBuilder().header("User-Agent", APP_UA).build() else request)
            }
            .apply { if (cacheDir != null) cache(Cache(File(cacheDir, "http"), 25L * 1024 * 1024)) }
            .build()
    }
}

suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            cont.resume(response) { _, _, _ -> response.close() }
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}
