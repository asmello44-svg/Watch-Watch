package com.watchwatcher.app.data.specs

import com.watchwatcher.app.data.db.CatalogDao
import com.watchwatcher.app.data.db.CatalogWatchEntity
import java.io.IOException

/**
 * Fills in pictures of watches from their manufacturers' websites. Pictures are linked, not copied: the app
 * shows them straight from the brand's site and keeps them in its image cache. A picture the user took or
 * picked for a watch in their collection always comes first; this only fills watches that have none.
 */
class WatchImages(
    private val dao: CatalogDao,
    private val specs: ManufacturerSpecsService,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /**
     * Looks for a picture of [watch] unless it has one or its brand's site was searched in the last two weeks.
     * [searchSitemaps] allows the larger search through the brand's sitemaps (meant for Wi-Fi); without it only
     * the product page already linked to the watch is read. Returns the picture found, if any.
     */
    suspend fun fill(watch: CatalogWatchEntity, searchSitemaps: Boolean): String? {
        if (!watch.imageUrl.isNullOrBlank()) return watch.imageUrl
        val at = now()
        val checked = watch.imageCheckedAt
        if (checked != null && at - checked < RETRY_AFTER_MS) return null
        if (!searchSitemaps && watch.manufacturerUrl == null) return null // nothing cheap to try; wait for Wi-Fi
        val found = try {
            specs.findImage(watch, searchSitemaps)
        } catch (e: IOException) {
            return null // offline or the site is down: try again next time
        }
        if (found != null) {
            dao.setManufacturerImage(watch.id, found.imageUrl, found.pageUrl, at)
        } else {
            dao.markImageChecked(watch.id, at)
        }
        return found?.imageUrl
    }

    suspend fun fill(catalogId: String, searchSitemaps: Boolean): String? =
        dao.get(catalogId)?.let { fill(it, searchSitemaps) }

    /** One background pass: watches in the collection and on the Wanted list first. Returns how many got a picture. */
    suspend fun fillMissing(limit: Int = BATCH): Int =
        dao.missingImages(checkedBefore = now() - RETRY_AFTER_MS, limit = limit)
            .count { fill(it, searchSitemaps = true) != null }

    companion object {
        const val RETRY_AFTER_MS = 14L * 24 * 60 * 60 * 1000
        const val BATCH = 15
    }
}
