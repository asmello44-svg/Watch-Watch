package com.watchwatcher.app.ui.compare

import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.ui.common.Fmt

/** One side of a comparison: a database watch, a watch of yours, or both. */
data class CompareWatch(
    /** "catalog:<id>" or "item:<id>", as used in [com.watchwatcher.app.ui.navigation.CompareRoute]. */
    val key: String,
    val brand: String,
    val model: String,
    val reference: String,
    val imageUrl: String?,
    val specs: CatalogWatchEntity?,
    val bestPrice: Double? = null,
    val bestPriceCurrency: String? = null,
    val bestPriceSeller: String? = null,
) {
    val name: String get() = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ")

    companion object {
        fun catalogKey(id: String) = "catalog:$id"
        fun itemKey(id: Long) = "item:$id"

        fun of(item: CollectionItemEntity?, catalog: CatalogWatchEntity?): CompareWatch? = when {
            item != null -> CompareWatch(itemKey(item.id), item.brand, item.model, item.reference, item.imageUri ?: catalog?.imageUrl, catalog)
            catalog != null -> CompareWatch(catalogKey(catalog.id), catalog.brand, catalog.model, catalog.reference, catalog.imageUrl, catalog)
            else -> null
        }
    }
}

/** A row of the comparison. [better] is 0 or 1 when one side clearly wins (more water resistance, a longer power reserve, a lower price). */
data class CompareRow(val label: String, val left: String?, val right: String?, val better: Int? = null)

object Comparison {

    fun rows(a: CompareWatch, b: CompareWatch, currency: String): List<CompareRow> {
        val x = a.specs
        val y = b.specs
        return listOf(
            row("Reference", a.reference.ifBlank { null }, b.reference.ifBlank { null }),
            row("Collection", x?.family, y?.family),
            row("Introduced", x?.year?.toString(), y?.year?.toString()),
            row("Case diameter", Fmt.mm(x?.caseDiameterMm), Fmt.mm(y?.caseDiameterMm)),
            row("Thickness", Fmt.mm(x?.caseThicknessMm), Fmt.mm(y?.caseThicknessMm)),
            row("Lug width", x?.lugWidthMm?.let { "$it mm" }, y?.lugWidthMm?.let { "$it mm" }),
            row("Case material", x?.caseMaterial, y?.caseMaterial),
            row("Dial", x?.dialColor, y?.dialColor),
            row("Crystal", x?.crystal, y?.crystal),
            row("Water resistance", Fmt.waterResistance(x?.waterResistanceM), Fmt.waterResistance(y?.waterResistanceM),
                higher(x?.waterResistanceM?.toDouble(), y?.waterResistanceM?.toDouble())),
            row("Movement", x?.movement, y?.movement),
            row("Winding", x?.movementType, y?.movementType),
            row("Power reserve", Fmt.hours(x?.powerReserveHours), Fmt.hours(y?.powerReserveHours),
                higher(x?.powerReserveHours?.toDouble(), y?.powerReserveHours?.toDouble())),
            row("Frequency", Fmt.vph(x?.frequencyVph), Fmt.vph(y?.frequencyVph)),
            row("Bracelet / strap", x?.bracelet, y?.bracelet),
            row("Functions", x?.complications?.takeIf { it.isNotEmpty() }?.joinToString(", "), y?.complications?.takeIf { it.isNotEmpty() }?.joinToString(", ")),
            retail(x, y, currency),
            bestNow(a, b, currency),
        ).filterNotNull()
    }

    private fun row(label: String, left: String?, right: String?, better: Int? = null): CompareRow? =
        if (left == null && right == null) null else CompareRow(label, left, right, better)

    /** Prices are only weighed against each other when they're in the same currency. */
    private fun retail(x: CatalogWatchEntity?, y: CatalogWatchEntity?, currency: String): CompareRow? {
        val cx = x?.msrpCurrency ?: currency
        val cy = y?.msrpCurrency ?: currency
        val better = if (cx == cy) lower(x?.msrp, y?.msrp) else null
        return row("Retail price", x?.msrp?.let { Money.format(it, cx) }, y?.msrp?.let { Money.format(it, cy) }, better)
    }

    private fun bestNow(a: CompareWatch, b: CompareWatch, currency: String): CompareRow? {
        val ca = a.bestPriceCurrency ?: currency
        val cb = b.bestPriceCurrency ?: currency
        fun text(w: CompareWatch, c: String) = w.bestPrice?.let { Money.format(it, c) + (w.bestPriceSeller?.let { s -> " at $s" } ?: "") }
        return row("Best price now", text(a, ca), text(b, cb), if (ca == cb) lower(a.bestPrice, b.bestPrice) else null)
    }

    private fun higher(l: Double?, r: Double?): Int? = when {
        l == null || r == null || l == r -> null
        l > r -> 0
        else -> 1
    }

    private fun lower(l: Double?, r: Double?): Int? = higher(r, l)
}
