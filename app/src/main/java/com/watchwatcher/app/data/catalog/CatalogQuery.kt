package com.watchwatcher.app.data.catalog

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery

/** A watch a search found: what ranking needs, without its specs, picture and description. */
data class CatalogKey(val id: String, val brand: String, val model: String, val reference: String)

/**
 * The search as one database query, so words and filters narrow the whole database at once rather than
 * a first few hundred matches read into memory.
 */
object CatalogQuery {
    /** @param tokens words from [SearchNormalizer.tokens]: letters, digits and `.-/` only, so nothing needs escaping. */
    fun build(tokens: List<String>, compactQuery: String, filters: CatalogFilters, limit: Int): SupportSQLiteQuery {
        val where = mutableListOf<String>()
        val args = mutableListOf<Any>()
        if (tokens.isNotEmpty()) {
            val words = tokens.joinToString(" AND ") { token ->
                args += "%$token%"
                // "126610-LN" and "126610LN" are the same reference: look for the compact form too.
                val compact = SearchNormalizer.compact(token)
                if (compact.isEmpty() || compact == token) "searchText LIKE ?" else "(searchText LIKE ? OR searchText LIKE ?)".also { args += "%$compact%" }
            }
            // "126610 LN", or "speed master": the words run together.
            where += if (compactQuery.length >= 4 && tokens.size > 1) "(($words) OR searchText LIKE ?)".also { args += "%$compactQuery%" } else "($words)"
        }
        filters.brand?.let { where += "brand = ? COLLATE NOCASE"; args += it }
        filters.movementType?.let { where += "movementType = ? COLLATE NOCASE"; args += it }
        filters.minDiameter?.let { where += "COALESCE(caseDiameterMm, 0) >= ?"; args += it }
        filters.maxDiameter?.let { where += "caseDiameterMm <= ?"; args += it }
        filters.material?.let { where += "caseMaterial LIKE ?"; args += "%$it%" }
        filters.feature?.let { if (it == "Diver") where += "waterResistanceM >= 200" else { where += "complications LIKE ?"; args += "%$it%" } }
        // Without words there is nothing to rank by, so the database can sort and stop at the limit itself.
        val tail = if (tokens.isEmpty()) " ORDER BY brand, model LIMIT $limit" else ""
        return SimpleSQLiteQuery("SELECT id, brand, model, reference FROM catalog_watches WHERE ${where.joinToString(" AND ").ifEmpty { "1" }}$tail", args.toTypedArray())
    }
}
