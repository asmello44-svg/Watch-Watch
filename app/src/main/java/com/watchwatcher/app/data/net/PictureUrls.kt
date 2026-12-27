package com.watchwatcher.app.data.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Asks image servers that resize on request for a smaller copy of a picture, so a list of
 * watches doesn't download multi-megabyte originals. Other addresses come back unchanged.
 */
object PictureUrls {

    /** The small picture beside an article's title. */
    const val SMALL_PX = 300

    /** Photos in lists and grids. */
    const val THUMBNAIL_PX = 600

    /** The large photo at the top of a watch's page. */
    const val HERO_PX = 1200

    fun sized(url: String?, px: Int): String? {
        if (url == null) return null
        val u = url.toHttpUrlOrNull() ?: return url
        val path = u.encodedPath
        return when {
            // Shopify (brand and dealer shops): ?width= scales the original.
            u.host == "cdn.shopify.com" || path.contains("/cdn/shop/") ->
                u.newBuilder().setQueryParameter("width", px.toString()).build().toString()
            // Grand Seiko and Seiko media library: mw/mh fit within a box.
            (u.host.endsWith("grand-seiko.com") || u.host.endsWith("seikowatches.com")) && path.contains("/-/media/") ->
                u.newBuilder().setQueryParameter("mw", px.toString()).setQueryParameter("mh", px.toString()).build().toString()
            // Wix sites: the image API is a path suffix ending in any file name.
            u.host == "static.wixstatic.com" && path.startsWith("/media/") && path.count { it == '/' } == 2 && u.query == null ->
                "$url/v1/fit/w_$px,h_$px,al_c/${path.substringAfterLast('/')}"
            else -> url
        }
    }
}
