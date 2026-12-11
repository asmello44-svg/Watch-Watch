package com.watchwatcher.app.data.collection

import com.watchwatcher.app.data.db.AccuracyReadingEntity
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionDao
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PriceDao
import com.watchwatcher.app.data.db.WearEntity
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable

data class BrandShare(val brand: String, val count: Int, val value: Double)

data class CollectionStats(
    val ownedCount: Int = 0,
    val wishlistCount: Int = 0,
    val soldCount: Int = 0,
    val totalPaid: Double = 0.0,
    val estimatedValue: Double = 0.0,
    val brands: List<BrandShare> = emptyList(),
    val mostWorn: Pair<CollectionItemEntity, Int>? = null,
    val wearsLast30Days: Int = 0,
    val wornToday: Set<Long> = emptySet(),
    val wearCounts: Map<Long, Int> = emptyMap(),
    val serviceDue: List<CollectionItemEntity> = emptyList(),
    /** Owned watches whose warranty runs out within [WARRANTY_NOTICE_DAYS]. */
    val warrantyEnding: List<CollectionItemEntity> = emptyList(),
    val movementMix: Map<String, Int> = emptyMap(),
    /** The owned watch logged as worn today (the latest one, if several). */
    val wearingToday: CollectionItemEntity? = null,
    /** Nothing worn yet today: the owned watch that has waited longest, never-worn ones first. */
    val suggestion: CollectionItemEntity? = null,
    /** Days since [suggestion] was last worn; null when it has never been worn. */
    val suggestionIdleDays: Long? = null,
) {
    val gain: Double get() = estimatedValue - totalPaid
    val gainPercent: Double? get() = if (totalPaid > 0) gain / totalPaid * 100 else null
}

data class CollectionSnapshot(val items: List<CollectionItemEntity>, val stats: CollectionStats)

class CollectionRepository(private val dao: CollectionDao, private val priceDao: PriceDao) {

    val items: Flow<List<CollectionItemEntity>> = dao.observeAll()

    val snapshot: Flow<CollectionSnapshot> = combine(dao.observeAll(), dao.observeWears()) { items, wears ->
        CollectionSnapshot(items, computeStats(items, wears, today()))
    }

    fun observe(id: Long) = dao.observe(id)
    fun observeByCatalog(catalogId: String) = dao.observeByCatalogId(catalogId)
    fun wearsFor(id: Long) = dao.observeWearsFor(id)
    fun readingsFor(id: Long) = dao.observeReadings(id)
    suspend fun addReading(reading: AccuracyReadingEntity): Long = dao.insertReading(reading)
    suspend fun deleteReading(id: Long) = dao.deleteReading(id)
    suspend fun get(id: Long) = dao.get(id)

    suspend fun save(item: CollectionItemEntity): Long =
        if (item.id == 0L) dao.insert(item) else dao.upsert(item).let { item.id }

    /**
     * Removes a watch. A Wanted watch's price tracking stops with it, so no more sale alerts arrive for a
     * watch the user no longer wants; a tracker linked to an owned or sold watch is kept but unlinked.
     */
    suspend fun delete(item: CollectionItemEntity) {
        if (item.status == OwnershipStatus.WISHLIST) priceDao.deleteTrackersForItem(item.id) else priceDao.unlinkTrackersForItem(item.id)
        dao.delete(item)
    }

    /** Moves a watch from the Wanted list into the collection, keeping what is known about the purchase. */
    suspend fun markBought(itemId: Long, price: Double?, shop: String?): Long {
        val item = dao.get(itemId) ?: return itemId
        dao.upsert(
            item.copy(
                status = OwnershipStatus.OWNED,
                purchaseDate = item.purchaseDate ?: System.currentTimeMillis(),
                purchasePrice = item.purchasePrice ?: price,
                purchasedFrom = item.purchasedFrom ?: shop,
            ),
        )
        return itemId
    }

    /**
     * Adds a database watch to the collection or the Wanted list, and returns the item's id.
     * A watch already on the Wanted list isn't added twice: marking it owned moves that entry
     * to the collection (keeping its notes and price tracking history), and adding it to Wanted
     * again returns the existing entry.
     */
    suspend fun addFromCatalog(watch: CatalogWatchEntity, status: OwnershipStatus): Long {
        val wanted = dao.byCatalogId(watch.id).firstOrNull { it.status == OwnershipStatus.WISHLIST }
        when {
            wanted != null && status == OwnershipStatus.WISHLIST -> return wanted.id
            wanted != null && status == OwnershipStatus.OWNED -> {
                dao.upsert(wanted.copy(status = OwnershipStatus.OWNED))
                return wanted.id
            }
        }
        return dao.insert(
            CollectionItemEntity(
                catalogId = watch.id,
                brand = watch.brand,
                model = watch.model,
                reference = watch.reference,
                status = status,
                imageUri = watch.imageUrl,
            ),
        )
    }

    /** Logs the watch as worn today; does nothing if it already is. */
    suspend fun wearToday(itemId: Long) {
        dao.insertWear(WearEntity(itemId = itemId, day = today()))
    }

    suspend fun toggleWornToday(itemId: Long): Boolean {
        val day = today()
        val inserted = dao.insertWear(WearEntity(itemId = itemId, day = day))
        return if (inserted == -1L) {
            dao.deleteWear(itemId, day)
            false
        } else {
            true
        }
    }

    // ---- Backup -----------------------------------------------------------------------------

    suspend fun exportJson(): String {
        val backup = Backup(
            version = 1,
            items = dao.getAll().map { BackupItem.from(it) },
            wears = dao.getAllWears().map { BackupWear(it.itemId, it.day) },
        )
        return backupJson.encodeToString(Backup.serializer(), backup)
    }

    /** Imports a backup created by [exportJson]; returns the number of watches added. */
    suspend fun importJson(text: String): Int {
        val backup = backupJson.decodeFromString(Backup.serializer(), text)
        val idMap = HashMap<Long, Long>()
        backup.items.forEach { b -> idMap[b.id] = dao.insert(b.toEntity()) }
        backup.wears.forEach { w -> idMap[w.itemId]?.let { dao.insertWear(WearEntity(itemId = it, day = w.day)) } }
        return backup.items.size
    }

    companion object {
        const val WARRANTY_NOTICE_DAYS = 30L
        private const val DAY_MS = 24L * 60 * 60 * 1000
        private val backupJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; prettyPrint = true }

        fun today(): Long = LocalDate.now(ZoneId.systemDefault()).toEpochDay()

        fun computeStats(items: List<CollectionItemEntity>, wears: List<WearEntity>, today: Long): CollectionStats {
            val owned = items.filter { it.status == OwnershipStatus.OWNED }
            val recentWears = wears.filter { it.day > today - 30 }
            val wearCounts = recentWears.groupingBy { it.itemId }.eachCount()
            val mostWorn = wearCounts.maxByOrNull { it.value }?.let { (id, count) -> owned.firstOrNull { it.id == id }?.let { it to count } }
            val nowMillis = System.currentTimeMillis()
            val serviceDue = owned.filter { item ->
                val last = item.lastServiceDate ?: item.purchaseDate ?: return@filter false
                val years = item.serviceIntervalYears ?: return@filter false
                val dueAt = last + years * 365L * 24 * 60 * 60 * 1000
                dueAt <= nowMillis + 30L * DAY_MS
            }
            val ownedIds = owned.map { it.id }.toSet()
            val wearingToday = wears.filter { it.day == today && it.itemId in ownedIds }.maxByOrNull { it.id }
                ?.let { w -> owned.firstOrNull { it.id == w.itemId } }
            val lastWorn = wears.groupBy { it.itemId }.mapValues { (_, w) -> w.maxOf { it.day } }
            val suggestion = if (wearingToday != null) null else
                owned.minWithOrNull(compareBy<CollectionItemEntity>({ lastWorn[it.id] ?: Long.MIN_VALUE }, { it.addedAt }))
            val warrantyEnding = owned.filter { item ->
                val until = item.warrantyUntil ?: return@filter false
                CalendarDates.daysFrom(LocalDate.ofEpochDay(today), until) in 0..WARRANTY_NOTICE_DAYS
            }
            return CollectionStats(
                ownedCount = owned.size,
                wishlistCount = items.count { it.status == OwnershipStatus.WISHLIST },
                soldCount = items.count { it.status == OwnershipStatus.SOLD },
                totalPaid = owned.sumOf { it.purchasePrice ?: 0.0 },
                estimatedValue = owned.sumOf { it.estimatedValue ?: it.purchasePrice ?: 0.0 },
                brands = owned.groupBy { it.brand }
                    .map { (brand, list) -> BrandShare(brand, list.size, list.sumOf { it.estimatedValue ?: it.purchasePrice ?: 0.0 }) }
                    .sortedWith(compareByDescending<BrandShare> { it.count }.thenByDescending { it.value }),
                mostWorn = mostWorn,
                wearsLast30Days = recentWears.size,
                wornToday = wears.filter { it.day == today }.map { it.itemId }.toSet(),
                wearCounts = wears.groupingBy { it.itemId }.eachCount(),
                serviceDue = serviceDue,
                warrantyEnding = warrantyEnding,
                wearingToday = wearingToday,
                suggestion = suggestion,
                suggestionIdleDays = suggestion?.let { s -> lastWorn[s.id]?.let { today - it } },
            )
        }
    }
}

@Serializable
private data class Backup(val version: Int, val items: List<BackupItem>, val wears: List<BackupWear>)

@Serializable
private data class BackupWear(val itemId: Long, val day: Long)

@Serializable
private data class BackupItem(
    val id: Long,
    val catalogId: String? = null,
    val brand: String,
    val model: String,
    val reference: String = "",
    val nickname: String? = null,
    val status: String = OwnershipStatus.OWNED.name,
    val purchaseDate: Long? = null,
    val purchasePrice: Double? = null,
    val purchasedFrom: String? = null,
    val soldPrice: Double? = null,
    val serialNumber: String? = null,
    val condition: String? = null,
    val hasBox: Boolean = false,
    val hasPapers: Boolean = false,
    val lastServiceDate: Long? = null,
    val serviceIntervalYears: Int? = null,
    val warrantyUntil: Long? = null,
    val notes: String? = null,
    val imageUri: String? = null,
    val estimatedValue: Double? = null,
    val addedAt: Long = 0,
    // Provenance, added later: defaults keep older exports readable.
    val purchaseChannel: String? = null,
    val papersDate: Long? = null,
    val certifications: List<String> = emptyList(),
    val extras: List<String> = emptyList(),
) {
    fun toEntity() = CollectionItemEntity(
        catalogId = catalogId, brand = brand, model = model, reference = reference, nickname = nickname,
        status = runCatching { OwnershipStatus.valueOf(status) }.getOrDefault(OwnershipStatus.OWNED),
        purchaseDate = purchaseDate, purchasePrice = purchasePrice, purchasedFrom = purchasedFrom, soldPrice = soldPrice,
        serialNumber = serialNumber, condition = condition, hasBox = hasBox, hasPapers = hasPapers,
        lastServiceDate = lastServiceDate, serviceIntervalYears = serviceIntervalYears, warrantyUntil = warrantyUntil, notes = notes,
        imageUri = imageUri?.takeIf { it.startsWith("http") }, estimatedValue = estimatedValue,
        addedAt = if (addedAt > 0) addedAt else System.currentTimeMillis(),
        purchaseChannel = purchaseChannel, papersDate = papersDate, certifications = certifications, extras = extras,
    )

    companion object {
        fun from(e: CollectionItemEntity) = BackupItem(
            id = e.id, catalogId = e.catalogId, brand = e.brand, model = e.model, reference = e.reference,
            nickname = e.nickname, status = e.status.name, purchaseDate = e.purchaseDate, purchasePrice = e.purchasePrice,
            purchasedFrom = e.purchasedFrom, soldPrice = e.soldPrice, serialNumber = e.serialNumber, condition = e.condition,
            hasBox = e.hasBox, hasPapers = e.hasPapers, lastServiceDate = e.lastServiceDate,
            serviceIntervalYears = e.serviceIntervalYears, warrantyUntil = e.warrantyUntil, notes = e.notes, imageUri = e.imageUri,
            estimatedValue = e.estimatedValue, addedAt = e.addedAt,
            purchaseChannel = e.purchaseChannel, papersDate = e.papersDate, certifications = e.certifications, extras = e.extras,
        )
    }
}
