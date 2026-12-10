package com.watchwatch.app.data.catalog

import android.content.Context
import com.watchwatch.app.data.db.CatalogDao
import com.watchwatch.app.data.db.CatalogWatchEntity
import com.watchwatch.app.data.net.Http
import com.watchwatch.app.data.settings.SettingsRepository
import com.watchwatch.app.data.specs.ExtractedProduct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class CatalogSyncResult(val added: Int, val updated: Int, val version: Int)

data class CatalogFilters(
    val brand: String? = null,
    val movementType: String? = null,
    val minDiameter: Double? = null,
    val maxDiameter: Double? = null,
)

class CatalogRepository(
    private val context: Context,
    private val dao: CatalogDao,
    private val http: Http,
    private val settings: SettingsRepository,
) {
    val all: Flow<List<CatalogWatchEntity>> = dao.observeAll()
    val brands: Flow<List<String>> = dao.observeBrands()
    val count: Flow<Int> = dao.observeCount()
    fun recentlyUpdated(limit: Int = 12) = dao.observeRecentlyUpdated(limit)
    fun observe(id: String) = dao.observe(id)
    fun observeByBrand(brand: String) = dao.observeByBrand(brand)
    suspend fun get(id: String) = dao.get(id)

    /** Loads the bundled seed catalog on first launch (and when the bundled file is newer). */
    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val bundled = runCatching {
            context.assets.open(BUNDLED_ASSET).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return@withContext
        val file = Http.json.decodeFromString(CatalogFile.serializer(), bundled)
        val current = settings.current()
        if (dao.count() == 0 || file.version > current.catalogVersion) {
            merge(file, CatalogWatchEntity.SOURCE_BUNDLED)
            if (file.version > current.catalogVersion) {
                settings.setCatalogSynced(current.lastCatalogSync, file.version)
            }
        }
    }

    /** Pulls the community catalog from the configured URL and merges any new or updated watches. */
    suspend fun syncRemote(): CatalogSyncResult {
        val s = settings.current()
        val body = http.get(s.catalogUrl, asBrowser = false)
        val file = Http.json.decodeFromString(CatalogFile.serializer(), body)
        val (added, updated) = merge(file, CatalogWatchEntity.SOURCE_REMOTE)
        settings.setCatalogSynced(System.currentTimeMillis(), maxOf(file.version, s.catalogVersion))
        return CatalogSyncResult(added, updated, file.version)
    }

    private suspend fun merge(file: CatalogFile, source: String): Pair<Int, Int> {
        val protectedIds = dao.locallyEnrichedIds().toSet()
        var added = 0
        var updated = 0
        val toWrite = file.watches.mapNotNull { dto ->
            val entity = dto.toEntity(source)
            val existing = dao.get(entity.id)
            when {
                existing == null -> { added++; entity }
                entity.id in protectedIds -> null // keep manufacturer/user enriched data
                existing.copy(updatedAt = 0, searchText = "") != entity.copy(updatedAt = 0, searchText = "") -> {
                    updated++
                    entity.copy(
                        imageUrl = entity.imageUrl ?: existing.imageUrl,
                        manufacturerUrl = entity.manufacturerUrl ?: existing.manufacturerUrl,
                        extraSpecs = existing.extraSpecs + entity.extraSpecs,
                    )
                }
                else -> null
            }
        }
        if (toWrite.isNotEmpty()) dao.upsertAll(toWrite)
        return added to updated
    }

    suspend fun search(query: String, filters: CatalogFilters = CatalogFilters(), limit: Int = 60): List<CatalogWatchEntity> =
        withContext(Dispatchers.Default) {
            val tokens = SearchNormalizer.tokens(query)
            val candidates = if (tokens.isEmpty()) {
                if (filters == CatalogFilters()) return@withContext emptyList()
                dao.searchByToken("")
            } else {
                dao.searchByToken(tokens.maxBy { it.length })
            }
            val compactQuery = SearchNormalizer.compact(query)
            candidates
                .filter { w -> tokens.all { t -> w.searchText.contains(t) } || (compactQuery.length >= 4 && SearchNormalizer.compact(w.reference).contains(compactQuery)) }
                .filter { w -> filters.brand == null || w.brand.equals(filters.brand, ignoreCase = true) }
                .filter { w -> filters.movementType == null || w.movementType.equals(filters.movementType, ignoreCase = true) }
                .filter { w -> filters.minDiameter == null || (w.caseDiameterMm ?: 0.0) >= filters.minDiameter }
                .filter { w -> filters.maxDiameter == null || (w.caseDiameterMm ?: Double.MAX_VALUE) <= filters.maxDiameter }
                .sortedWith(
                    compareByDescending<CatalogWatchEntity> { score(it, tokens, compactQuery) }
                        .thenBy { it.brand }
                        .thenBy { it.model },
                )
                .take(limit)
        }

    private fun score(w: CatalogWatchEntity, tokens: List<String>, compactQuery: String): Int {
        var s = 0
        val ref = SearchNormalizer.compact(w.reference)
        if (compactQuery.isNotEmpty() && ref == compactQuery) s += 100
        if (compactQuery.length >= 4 && ref.startsWith(compactQuery)) s += 40
        val brand = SearchNormalizer.normalize(w.brand)
        val model = SearchNormalizer.normalize(w.model)
        tokens.forEach { t ->
            if (brand.startsWith(t)) s += 10
            if (model.startsWith(t)) s += 8
            if (model.split(' ').any { it == t }) s += 6
        }
        return s
    }

    suspend fun upsert(entity: CatalogWatchEntity) = dao.upsert(entity.withSearchText())

    /** Adds a user-created watch to the local database and returns its id. */
    suspend fun addCustom(dto: CatalogWatchDto): String {
        val entity = dto.toEntity(CatalogWatchEntity.SOURCE_USER)
        dao.upsert(entity)
        return entity.id
    }

    /**
     * Merges data extracted from the manufacturer's product page into a catalog entry.
     * Values found on the official page win over seed data.
     */
    suspend fun applyManufacturerData(id: String, product: ExtractedProduct, pageUrl: String): CatalogWatchEntity? {
        val existing = dao.get(id) ?: return null
        val n = product.normalized
        val merged = existing.copy(
            caseDiameterMm = n.caseDiameterMm ?: existing.caseDiameterMm,
            caseThicknessMm = n.caseThicknessMm ?: existing.caseThicknessMm,
            lugWidthMm = n.lugWidthMm ?: existing.lugWidthMm,
            caseMaterial = n.caseMaterial ?: existing.caseMaterial,
            dialColor = n.dialColor ?: existing.dialColor,
            crystal = n.crystal ?: existing.crystal,
            waterResistanceM = n.waterResistanceM ?: existing.waterResistanceM,
            movement = n.movement ?: existing.movement,
            movementType = n.movementType ?: existing.movementType,
            powerReserveHours = n.powerReserveHours ?: existing.powerReserveHours,
            frequencyVph = n.frequencyVph ?: existing.frequencyVph,
            bracelet = n.bracelet ?: existing.bracelet,
            msrp = product.price ?: existing.msrp,
            msrpCurrency = product.currency ?: existing.msrpCurrency,
            imageUrl = product.imageUrl ?: existing.imageUrl,
            description = product.description ?: existing.description,
            manufacturerUrl = pageUrl,
            extraSpecs = existing.extraSpecs + product.specs,
            source = CatalogWatchEntity.SOURCE_MANUFACTURER,
            updatedAt = System.currentTimeMillis(),
            specsFetchedAt = System.currentTimeMillis(),
        ).withSearchText()
        dao.upsert(merged)
        return merged
    }

    companion object {
        const val BUNDLED_ASSET = "catalog/watches.json"
    }
}
