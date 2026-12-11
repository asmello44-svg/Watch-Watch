package com.watchwatcher.app.widget

import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import com.watchwatcher.app.Features
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.watchwatcher.app.data.net.PictureUrls
import com.watchwatcher.app.ui.common.isProductPhoto
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Watch photos for the widgets. A widget can't load pictures from the web itself, so they're fetched
 * (through the app's image cache) and handed over as small bitmaps; a photo that can't be loaded
 * shows the brand's initials instead.
 */
object WidgetImages {
    /** Big enough to stay sharp on the largest tile, small enough for the launcher's memory limit. */
    const val SIZE_PX = 288
    /** Today's watch, the suggestion and the deal, plus the longest Wanted list a widget shows (8 rows). */
    const val MAX_PICTURES = 11

    suspend fun load(context: Context, urls: List<String>): Map<String, Bitmap> = coroutineScope {
        urls.distinct().take(MAX_PICTURES)
            .map { url -> async { url to fetch(context, url) } }
            .awaitAll()
            .mapNotNull { (url, bitmap) -> bitmap?.let { url to it } }
            .toMap()
    }

    private suspend fun fetch(context: Context, url: String): Bitmap? = if (!Features.photoAllowed(url)) null else withTimeoutOrNull(10_000) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(if (isProductPhoto(url)) PictureUrls.sized(url, SIZE_PX) ?: url else url)
                .size(SIZE_PX)
                .allowHardware(false) // widgets are drawn in the launcher's process, which needs a plain bitmap
                .build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        }.getOrNull()
    }
}
