package com.watchwatcher.app.data.catalog

import com.watchwatcher.app.data.snap.KnownReference
import android.content.Context
import com.watchwatcher.app.data.db.CatalogDao
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.FeaturedKey
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.net.HttpException
import com.watchwatcher.app.data.settings.SettingsRepository
import com.watchwatcher.app.data.specs.ExtractedProduct
import com.watchwatcher.app.data.specs.Manufacturers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

data class CatalogSyncResult(val added: Int, val updated: Int, val version: Int)

/** An online update that failed, with a message written for the user rather than the network log. */
class CatalogSyncException(message: String, cause: Throwable) : Exception(message, cause)

data class CatalogFilters(
    val brand: String? = null,
    val movementType: String? = null,
    val minDiameter: Double? = null,
    val maxDiameter: Double? = null,
    /** Case material keyword, e.g. "Steel" also matches "Oystersteel". */
    val material: String? = null,
    /** A complication such as "Chronograph" or "GMT"; "Diver" means 200 m+ water resistance. */
    val feature: String? = null,
) {
    fun matches(w: CatalogWatchEntity): Boolean =
        (brand == null || w.brand.equals(brand, ignoreCase = true)) &&
            (movementType == null || w.movementType.equals(movementType, ignoreCase = true)) &&
            (minDiameter == null || (w.caseDiameterMm ?: 0.0) >= minDiameter) &&
            (maxDiameter == null || (w.caseDiameterMm ?: Double.MAX_VALUE) <= maxDiameter) &&
            (material == null || w.caseMaterial.orEmpty().contains(material, ignoreCase = true)) &&
            (
                feature == null ||
                    if (feature == "Diver") (w.waterResistanceM ?: 0) >= 200 else w.complications.any { it.contains(feature, ignoreCase = true) }
                )
}

class CatalogRepository(
    private val context: Context,
    private val dao: CatalogDao,
    private val http: Http,
    private val settings: SettingsRepository,
) {
    /** Pictures of the catalog watches the user keeps, wants or tracks, by catalog id. */
    val linkedPictures: Flow<Map<String, String>> = dao.observeLinkedPictures()
        .map { rows -> rows.associate { it.id to it.imageUrl } }
        .distinctUntilChanged()
    val brands: Flow<List<String>> = dao.observeBrands()
    val count: Flow<Int> = dao.observeCount()
    /** One watch per brand, newest releases first, only watches with a picture. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun featured(limit: Int = 12): Flow<List<CatalogWatchEntity>> = dao.observeFeaturedKeys()
        .map { featuredIds(it, limit) }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyList()) else dao.observeByIds(ids).map { found ->
                val byId = found.associateBy { it.id }
                ids.mapNotNull { byId[it] }
            }
        }
        .distinctUntilChanged()
    /** Watches added by the new-release check, newest first. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val newReleases: Flow<List<CatalogWatchEntity>> = settings.recentReleases.flatMapLatest { ids ->
        if (ids.isEmpty()) flowOf(emptyList()) else dao.observeByIds(ids).map { found ->
            val byId = found.associateBy { it.id }
            ids.mapNotNull { byId[it] }
        }
    }
    fun observe(id: String) = dao.observe(id)
    fun observeByBrand(brand: String) = dao.observeByBrand(brand)
    suspend fun get(id: String) = dao.get(id)

    /** Loads the bundled seed catalog on first launch (and when the bundled file is newer). */
    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val current = settings.current()
        // The version is in the first line or two. Reading only that keeps every later launch from parsing the whole list.
        if (current.catalogVersion > 0 && dao.count() > 0) {
            val version = runCatching { bundledVersion() }.getOrNull()
            if (version != null && version <= current.catalogVersion) return@withContext
        }
        val bundled = runCatching {
            context.assets.open(BUNDLED_ASSET).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return@withContext
        val file = Http.json.decodeFromString(CatalogFile.serializer(), bundled)
        if (dao.count() == 0 || file.version > current.catalogVersion) {
            merge(file, CatalogWatchEntity.SOURCE_BUNDLED)
            if (file.version > current.catalogVersion) {
                settings.setCatalogSynced(current.lastCatalogSync, file.version)
            }
        }
    }

    private fun bundledVersion(): Int? = context.assets.open(BUNDLED_ASSET).bufferedReader().use { reader ->
        val start = CharArray(200)
        val read = reader.read(start)
        if (read <= 0) null else VERSION.find(String(start, 0, read))?.groupValues?.get(1)?.toIntOrNull()
    }

    /**
     * Pulls the community catalog from the configured URL and merges any new or updated watches.
     * @throws CatalogSyncException with a message to show the user.
     */
    suspend fun syncRemote(): CatalogSyncResult {
        val s = settings.current()
        val file = try {
            Http.json.decodeFromString(CatalogFile.serializer(), http.get(s.catalogUrl))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw CatalogSyncException(syncErrorMessage(e, dao.count()), e)
        }
        if (file.version < s.catalogVersion) {
            // The online list is older than the one already here (a newer app brought a newer list):
            // applying it would undo the newer corrections, and bring back entries it merged or removed.
            settings.setCatalogSynced(System.currentTimeMillis(), s.catalogVersion)
            return CatalogSyncResult(0, 0, s.catalogVersion)
        }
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
                else -> {
                    val merged = entity.copy(
                        imageUrl = entity.imageUrl ?: existing.imageUrl,
                        manufacturerUrl = entity.manufacturerUrl ?: existing.manufacturerUrl,
                        extraSpecs = existing.extraSpecs + entity.extraSpecs,
                        specsFetchedAt = existing.specsFetchedAt,
                        imageCheckedAt = existing.imageCheckedAt,
                    )
                    // Where the entry came from (bundled or remote) is bookkeeping, not a change to the watch.
                    if (merged.sameWatchAs(existing)) null else merged.also { updated++ }
                }
            }
        }
        if (toWrite.isNotEmpty()) dao.upsertAll(toWrite)
        for ((from, to) in file.merged) {
            if (from != to && dao.get(from) != null && dao.get(to) != null) dao.retire(from, to)
        }
        return added to updated
    }

    suspend fun search(query: String, filters: CatalogFilters = CatalogFilters(), limit: Int = 60): List<CatalogWatchEntity> =
        withContext(Dispatchers.Default) {
            // Collector nicknames ("Pepsi", "BB58") resolve to exact references.
            WatchNicknames.find(query)?.let { nick ->
                val rest = SearchNormalizer.tokens(nick.rest).filterNot { SearchNormalizer.normalize(nick.brand).contains(it) }
                val hits = nick.references.flatMap { dao.searchByToken(it) }
                    .filter { SearchNormalizer.compact(it.reference) in nick.references }
                    .filter { w -> rest.all { t -> w.searchText.contains(t) } }
                    .filter(filters::matches)
                    .distinctBy { it.id }
                if (hits.isNotEmpty()) return@withContext hits.take(limit)
            }
            val tokens = SearchNormalizer.tokens(query)
            val candidates = if (tokens.isEmpty()) {
                if (filters == CatalogFilters()) return@withContext emptyList()
                dao.all()
            } else {
                // "126610-LN" and "126610LN" are the same reference: look up the compact form too.
                val longest = tokens.maxBy { it.length }
                val compactLongest = SearchNormalizer.compact(longest)
                val byToken = dao.searchByToken(longest)
                if (compactLongest.length >= 4 && compactLongest != longest) (byToken + dao.searchByToken(compactLongest)).distinctBy { it.id } else byToken
            }
            val compactQuery = SearchNormalizer.compact(query)
            candidates
                .filter { w ->
                    tokens.all { t -> w.searchText.contains(t) || SearchNormalizer.compact(t).let { c -> c.isNotEmpty() && w.searchText.contains(c) } } ||
                        (compactQuery.length >= 4 && SearchNormalizer.compact(w.reference).contains(compactQuery))
                }
                .filter(filters::matches)
                .sortedWith(
                    compareByDescending<CatalogWatchEntity> { score(it, tokens, compactQuery) }
                        .thenBy { it.brand }
                        .thenBy { it.model },
                )
                .take(limit)
        }

    /** Brands, collections and nicknames that match what the user is typing. */
    suspend fun suggestions(query: String, limit: Int = 8): List<SearchSuggestion> = withContext(Dispatchers.Default) {
        val q = SearchNormalizer.normalize(query)
        if (q.length < 2) return@withContext emptyList()
        fun starts(text: String) = SearchNormalizer.normalize(text).let { t -> t.startsWith(q) || t.split(' ').any { it.startsWith(q) } }
        val pairs = dao.brandFamilies()
        val brands = pairs.map { it.brand }.distinct()
            .filter { b -> starts(b) || Manufacturers.forBrand(b)?.aliases.orEmpty().any(::starts) }
            .map { SearchSuggestion(SuggestionKind.BRAND, it, it, "") }
        val collections = pairs.filter { it.family != null && (starts(it.family) || SearchNormalizer.normalize("${it.brand} ${it.family}").startsWith(q)) }
            .map { SearchSuggestion(SuggestionKind.COLLECTION, "${it.brand} ${it.family}", it.brand, it.family!!) }
        val nicknames = WatchNicknames.startingWith(q)
            .map { (nick, brand) -> SearchSuggestion(SuggestionKind.NICKNAME, "\u201c${nick.replaceFirstChar(Char::uppercase)}\u201d · $brand", brand, nick) }
        (brands + collections + nicknames).distinctBy { it.label }.take(limit)
    }

    private fun syncErrorMessage(e: Exception, watches: Int): String {
        val kept = if (watches == 1) "The watch already in the app still works." else "The $watches watches already in the app still work."
        return when {
            e is HttpException && e.code in setOf(401, 403, 404) ->
                "The online watch database isn't available at its address yet. $kept"
            e is HttpException -> "The watch database server had a problem (error ${e.code}). Try again later. $kept"
            e is kotlinx.serialization.SerializationException || e is IllegalArgumentException ->
                "The online watch database couldn't be read. $kept"
            else -> "Couldn't reach the online watch database. Check your internet connection. $kept"
        }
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

    /** Every watch's reference, to recognise one on a card. */
    suspend fun references(): List<KnownReference> = dao.references()

    /** The watch with exactly this reference, however it's punctuated. */
    suspend fun findByReference(brand: String, reference: String): CatalogWatchEntity? {
        val key = SearchNormalizer.compact(reference).ifEmpty { return null }
        val maker = SearchNormalizer.normalize(brand)
        return dao.searchByToken(key).firstOrNull { SearchNormalizer.compact(it.reference) == key && SearchNormalizer.normalize(it.brand) == maker }
    }

    /**
     * Adds a watch found in its brand's store. Returns it, or null when the database already has it
     * (the same store page, or the same brand and model).
     */
    suspend fun addRelease(dto: CatalogWatchDto): CatalogWatchEntity? {
        // The same product can be stored with or without "www." or a language prefix, so compare the
        // product's handle, the last part of its address.
        dto.manufacturerUrl?.let { url ->
            val handle = productHandle(url)
            if (dao.manufacturerUrlsFor(dto.brand.trim()).any { it == url || (handle != null && productHandle(it) == handle) }) return null
        }
        val entity = dto.toEntity(CatalogWatchEntity.SOURCE_RELEASE).withSearchText()
        if (dao.get(entity.id) != null) return null
        dao.upsert(entity)
        return entity
    }

    /**
     * Adds a user-created watch to the local database and returns its id. When the database already has
     * this watch, its entry is kept (only a missing image is filled in), so its specs and updates survive.
     */
    suspend fun addCustom(dto: CatalogWatchDto): String {
        val entity = dto.toEntity(CatalogWatchEntity.SOURCE_USER)
        val existing = dao.get(entity.id)
        if (existing != null) {
            if (existing.imageUrl == null && entity.imageUrl != null) dao.upsert(existing.copy(imageUrl = entity.imageUrl))
            return existing.id
        }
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
        private val VERSION = Regex("\"version\"\\s*:\\s*(\\d+)")

        /** A store product's handle ("field-pro-39" in ".../en/products/field-pro-39?variant=1"), decoded and lowercased. */
        fun productHandle(url: String): String? =
            url.substringAfter("/products/", "").substringBefore('?').substringBefore('#').trimEnd('/')
                .let { runCatching { java.net.URLDecoder.decode(it, Charsets.UTF_8.name()) }.getOrDefault(it) }
                .lowercase().ifBlank { null }

        /** One watch per brand, newest releases first. [keys] are watches with a picture. */
        fun featuredIds(keys: List<FeaturedKey>, limit: Int): List<String> =
            keys.sortedWith(compareByDescending<FeaturedKey> { it.year ?: 0 }.thenByDescending { it.updatedAt })
                .distinctBy { it.brand }
                .take(limit)
                .map { it.id }

        fun featuredFrom(watches: List<CatalogWatchEntity>, limit: Int): List<CatalogWatchEntity> {
            val byId = watches.associateBy { it.id }
            val keys = watches.filter { !it.imageUrl.isNullOrBlank() }.map { FeaturedKey(it.id, it.brand, it.year, it.updatedAt) }
            return featuredIds(keys, limit).map(byId::getValue)
        }

        const val BUNDLED_ASSET = "catalog/watches.json"
    }
}

/** Same watch data, ignoring bookkeeping (where the entry came from, when it was written, the search index). */
internal fun CatalogWatchEntity.sameWatchAs(other: CatalogWatchEntity): Boolean =
    copy(source = "", updatedAt = 0, searchText = "", imageCheckedAt = null) ==
        other.copy(source = "", updatedAt = 0, searchText = "", imageCheckedAt = null)
