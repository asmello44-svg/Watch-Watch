package com.watchwatcher.app.data.share

import com.watchwatcher.app.data.catalog.CatalogIds
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.net.Urls

/**
 * What a shared picture, message or QR code says about a watch: the model and its public specs.
 * Never what was paid, the serial number, notes, receipts or anything else from the owner's records.
 */
data class SharedWatch(
    val brand: String,
    val model: String,
    val reference: String = "",
    val photo: String? = null,
    /** "39 mm · Automatic · 200 m" */
    val facts: String = "",
    val catalogId: String? = null,
    /** Its page on the brand's or a dealer's site. */
    val page: String? = null,
    val status: OwnershipStatus? = null,
) {
    val name: String get() = "$brand $model".trim()

    companion object {
        fun of(item: CollectionItemEntity?, catalog: CatalogWatchEntity?): SharedWatch? {
            val brand = item?.brand ?: catalog?.brand ?: return null
            return SharedWatch(
                brand = brand,
                model = item?.model ?: catalog?.model.orEmpty(),
                reference = item?.reference?.takeIf { it.isNotBlank() } ?: catalog?.reference.orEmpty(),
                photo = item?.imageUri?.takeIf { it.isNotBlank() } ?: catalog?.imageUrl,
                facts = facts(catalog),
                catalogId = catalog?.id ?: item?.catalogId,
                page = catalog?.manufacturerUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
                status = item?.status,
            )
        }

        private fun facts(c: CatalogWatchEntity?): String = listOfNotNull(
            c?.caseDiameterMm?.let { if (it % 1.0 == 0.0) "${it.toInt()} mm" else "$it mm" },
            c?.movementType,
            c?.waterResistanceM?.takeIf { it > 0 }?.let { "$it m" },
        ).joinToString(" · ")
    }
}

/** The QR code for one watch: a web page any phone can open, carrying the watch's id for Watch-Watcher. */
object WatchLinks {
    private const val MARK = "ww="
    private val id = Regex("[a-z0-9][a-z0-9-]{1,159}")

    /** The page to open: the watch's own page, or a web search for it when it has none. */
    fun page(w: SharedWatch): String =
        w.page ?: ("https://www.google.com/search?q=" + Urls.encode(listOf(w.brand, w.model, w.reference).filter { it.isNotBlank() }.joinToString(" ")))

    /**
     * What the QR code says. The id goes after "#", which browsers keep to themselves: the page opens
     * as usual on any phone, and Watch-Watcher's own scanner reads the id and opens the watch.
     */
    fun forQr(w: SharedWatch): String {
        val page = page(w).substringBefore('#')
        val catalogId = (w.catalogId ?: CatalogIds.idFor(w.brand, w.model, w.reference)).takeIf(id::matches) ?: return page
        return "$page#$MARK$catalogId"
    }

    /** The watch id in a link made by [forQr], or null. */
    fun catalogIdIn(text: String): String? =
        text.substringAfter("#$MARK", "").takeWhile { it in 'a'..'z' || it in '0'..'9' || it == '-' }.takeIf(id::matches)
}
