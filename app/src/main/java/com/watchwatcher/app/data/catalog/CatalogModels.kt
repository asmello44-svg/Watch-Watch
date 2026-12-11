package com.watchwatcher.app.data.catalog

import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.specs.Manufacturers
import kotlinx.serialization.Serializable

/** File format of both the bundled seed catalog and the remote, updatable catalog. */
@Serializable
data class CatalogFile(
    val version: Int = 1,
    val updatedAt: String? = null,
    val watches: List<CatalogWatchDto> = emptyList(),
    /**
     * Entries folded into another one, such as a duplicate: old id to the id that replaces it. Watches
     * in the collection and price trackers linked to the old entry move to the new one, then the old
     * entry is removed.
     */
    val merged: Map<String, String> = emptyMap(),
)

@Serializable
data class CatalogWatchDto(
    val id: String? = null,
    val brand: String,
    val family: String? = null,
    val model: String,
    val reference: String = "",
    val year: Int? = null,
    val caseDiameterMm: Double? = null,
    val caseThicknessMm: Double? = null,
    val lugWidthMm: Int? = null,
    val caseMaterial: String? = null,
    val dialColor: String? = null,
    val crystal: String? = null,
    val waterResistanceM: Int? = null,
    val movement: String? = null,
    val movementType: String? = null,
    val powerReserveHours: Int? = null,
    val frequencyVph: Int? = null,
    val bracelet: String? = null,
    val complications: List<String> = emptyList(),
    val msrp: Double? = null,
    val msrpCurrency: String? = null,
    val imageUrl: String? = null,
    val manufacturerUrl: String? = null,
    val description: String? = null,
) {
    fun toEntity(source: String): CatalogWatchEntity = CatalogWatchEntity(
        id = id ?: CatalogIds.idFor(brand, model, reference),
        brand = brand.trim(),
        family = family,
        model = model.trim(),
        reference = reference.trim(),
        year = year,
        caseDiameterMm = caseDiameterMm,
        caseThicknessMm = caseThicknessMm,
        lugWidthMm = lugWidthMm,
        caseMaterial = caseMaterial,
        dialColor = dialColor,
        crystal = crystal,
        waterResistanceM = waterResistanceM,
        movement = movement,
        movementType = movementType,
        powerReserveHours = powerReserveHours,
        frequencyVph = frequencyVph,
        bracelet = bracelet,
        complications = complications,
        msrp = msrp,
        msrpCurrency = msrpCurrency,
        imageUrl = imageUrl,
        manufacturerUrl = manufacturerUrl,
        description = description,
        source = source,
    ).withSearchText()
}

object CatalogIds {
    private val separators = Regex("[^a-z0-9]+")

    fun idFor(brand: String, model: String, reference: String): String =
        SearchNormalizer.normalize(listOf(brand, model, reference).joinToString(" "))
            .replace(separators, "-")
            .trim('-')
}

object SearchNormalizer {
    private val diacritics = Regex("\\p{Mn}+")
    private val notKept = Regex("[^a-z0-9.\\-/ ]")
    private val spaces = Regex("\\s+")

    /**
     * Lowercase words of letters, digits and `.-/`, one space apart, accents removed: "Grand Seiko
     * & Co." becomes "grand seiko co.". Screens call this for every shop and seller name they show,
     * so plain ASCII text (nearly all of it) takes a quick path with the same result.
     */
    fun normalize(text: String): String {
        for (ch in text) if (ch.code >= 128) return normalizeAny(text)
        return normalizeAscii(text)
    }

    internal fun normalizeAny(text: String): String {
        val decomposed = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
        return diacritics.replace(decomposed, "").lowercase()
            .replace('&', ' ')
            .replace(notKept, " ")
            .replace(spaces, " ")
            .trim()
    }

    private fun normalizeAscii(text: String): String {
        val out = StringBuilder(text.length)
        var gap = false
        for (ch in text) {
            val c = if (ch in 'A'..'Z') ch + ('a' - 'A') else ch
            if (c in 'a'..'z' || c in '0'..'9' || c == '.' || c == '-' || c == '/') {
                if (gap && out.isNotEmpty()) out.append(' ')
                gap = false
                out.append(c)
            } else {
                gap = true // a space, '&' or other punctuation: one space between words
            }
        }
        return out.toString()
    }

    /** Lowercase alphanumerics only; used to match reference numbers like "126610LN" vs "126610-ln". */
    fun compact(text: String): String {
        val n = normalize(text)
        val out = StringBuilder(n.length)
        for (c in n) if (c in 'a'..'z' || c in '0'..'9') out.append(c)
        return out.toString()
    }

    fun tokens(query: String): List<String> =
        normalize(query).split(' ').map { it.trim('.', '-', '/') }.filter { it.isNotBlank() }
}

fun CatalogWatchEntity.withSearchText(): CatalogWatchEntity {
    val parts = listOfNotNull(brand, family, model, reference, SearchNormalizer.compact(reference), movement, dialColor, caseMaterial) +
        Manufacturers.forBrand(brand)?.aliases.orEmpty() + complications
    return copy(searchText = SearchNormalizer.normalize(parts.joinToString(" ")))
}
