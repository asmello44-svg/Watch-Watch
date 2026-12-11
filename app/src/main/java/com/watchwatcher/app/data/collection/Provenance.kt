package com.watchwatcher.app.data.collection

import com.watchwatcher.app.data.price.ShopType
import com.watchwatcher.app.data.price.Shops

/** The choices offered for where a watch came from and what came with it. */
object Provenance {
    /** How the watch was bought. */
    val CHANNELS = listOf("Brand boutique", "Authorized dealer", "Pre-owned dealer", "Private sale", "Auction", "Gift", "Inherited")

    /** Certificates and checks that vouch for the watch. */
    val CERTIFICATIONS = listOf(
        "Certified pre-owned",
        "Chronometer certificate (COSC)",
        "Master Chronometer (METAS)",
        "Certificate of authenticity",
        "Independent appraisal",
    )

    /** Other things in the set, besides the box and papers. */
    val EXTRAS = listOf("Hang tags", "Extra links", "Spare strap", "Original receipt", "Service papers", "Travel pouch", "Manual")

    /** How a watch from this shop was bought, when the app knows the shop; null otherwise. */
    fun channelFor(shopName: String): String? = when (Shops.match(shopName, null)?.type) {
        ShopType.BOUTIQUE -> "Brand boutique"
        ShopType.AUTHORIZED -> "Authorized dealer"
        ShopType.PRE_OWNED -> "Pre-owned dealer"
        ShopType.RETAILER, null -> null
    }

    /** "Box and papers", "Box only", … for lists and reports. */
    fun setLabel(hasBox: Boolean, hasPapers: Boolean): String = when {
        hasBox && hasPapers -> "Full set (box and papers)"
        hasBox -> "Box only"
        hasPapers -> "Papers only"
        else -> "Watch only"
    }
}
