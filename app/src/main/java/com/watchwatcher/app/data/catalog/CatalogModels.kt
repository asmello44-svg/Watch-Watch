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
    fun idFor(brand: String, model: String, reference: String): String =
        SearchNormalizer.normalize(listOf(brand, model, reference).joinToString(" "))
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
}

object SearchNormalizer {
    private val diacritics = Regex("\\p{Mn}+")

    fun normalize(text: String): String {
        val decomposed = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
        return diacritics.replace(decomposed, "").lowercase()
            .replace('&', ' ')
            .replace(Regex("[^a-z0-9.\\-/ ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** Lowercase alphanumerics only; used to match reference numbers like "126610LN" vs "126610-ln". */
    fun compact(text: String): String = normalize(text).replace(Regex("[^a-z0-9]"), "")

    fun tokens(query: String): List<String> =
        normalize(query).split(' ').map { it.trim('.', '-', '/') }.filter { it.isNotBlank() }
}

fun CatalogWatchEntity.withSearchText(): CatalogWatchEntity {
    val parts = listOfNotNull(brand, family, model, reference, SearchNormalizer.compact(reference), movement, dialColor, caseMaterial) +
        Manufacturers.forBrand(brand)?.aliases.orEmpty() + complications
    return copy(searchText = SearchNormalizer.normalize(parts.joinToString(" ")))
}
