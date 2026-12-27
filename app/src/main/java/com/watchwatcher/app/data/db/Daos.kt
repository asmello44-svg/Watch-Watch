package com.watchwatcher.app.data.db

import com.watchwatcher.app.data.snap.KnownReference
import androidx.room.Dao
import com.watchwatcher.app.data.catalog.CatalogKey
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

/** A brand and one of its collections. */
data class BrandFamily(val brand: String, val family: String?)

/** A catalog watch's picture, for thumbnails of watches the user keeps or follows. */
data class CatalogPicture(val id: String, val imageUrl: String)

/** What choosing the featured watches needs, without loading every watch's details. */

@Dao
interface CatalogDao {
    /**
     * Pictures of the catalog watches in the collection, the Wanted list or a price tracker.
     * Small on purpose: the list screens only need these few, not the whole database.
     */
    @Query(
        """SELECT id, imageUrl FROM catalog_watches WHERE imageUrl IS NOT NULL AND imageUrl != ''
        AND (id IN (SELECT catalogId FROM collection_items) OR id IN (SELECT catalogId FROM price_trackers))""",
    )
    fun observeLinkedPictures(): Flow<List<CatalogPicture>>

    /**
     * One watch per brand, the brand's newest with a picture, newest first. With MAX(), SQLite takes the other
     * columns from the row that has it. The year counts first; when the entry was written breaks ties.
     */
    @Query(
        """SELECT * FROM catalog_watches WHERE id IN (
            SELECT id FROM (
                SELECT id, MAX(COALESCE(year, 0) * 100000000000000 + updatedAt) AS newest FROM catalog_watches
                WHERE imageUrl IS NOT NULL AND imageUrl != '' GROUP BY brand ORDER BY newest DESC LIMIT :limit
            )
        ) ORDER BY COALESCE(year, 0) DESC, updatedAt DESC, brand""",
    )
    fun observeFeatured(limit: Int): Flow<List<CatalogWatchEntity>>

    @Query("SELECT * FROM catalog_watches WHERE id = :id")
    fun observe(id: String): Flow<CatalogWatchEntity?>

    @Query("SELECT * FROM catalog_watches WHERE id = :id")
    suspend fun get(id: String): CatalogWatchEntity?

    @Query("SELECT * FROM catalog_watches WHERE searchText LIKE '%' || :token || '%' LIMIT 400")
    suspend fun searchByToken(token: String): List<CatalogWatchEntity>

    /** The watches a search finds, with just enough to rank them: see [com.watchwatcher.app.data.catalog.CatalogQuery]. */
    @RawQuery
    suspend fun findKeys(query: SupportSQLiteQuery): List<CatalogKey>

    @Query("SELECT * FROM catalog_watches WHERE brand = :brand ORDER BY model")
    fun observeByBrand(brand: String): Flow<List<CatalogWatchEntity>>

    @Query("SELECT id, brand, model, reference FROM catalog_watches WHERE reference != ''")
    suspend fun references(): List<KnownReference>

    @Query("SELECT DISTINCT brand FROM catalog_watches ORDER BY brand")
    fun observeBrands(): Flow<List<String>>

    @Query("SELECT DISTINCT brand, family FROM catalog_watches ORDER BY brand, family")
    suspend fun brandFamilies(): List<BrandFamily>

    @Query("SELECT * FROM catalog_watches")
    suspend fun all(): List<CatalogWatchEntity>

    @Query("SELECT COUNT(*) FROM catalog_watches")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM catalog_watches")
    suspend fun count(): Int

    /** Two at most: enough to tell a watch's own page from one that several watches share. */
    @Query("SELECT * FROM catalog_watches WHERE manufacturerUrl = :url LIMIT 2")
    suspend fun byManufacturerUrl(url: String): List<CatalogWatchEntity>

    @Query("SELECT * FROM catalog_watches WHERE id IN (:ids)")
    suspend fun getAll(ids: List<String>): List<CatalogWatchEntity>

    @Query("SELECT manufacturerUrl FROM catalog_watches WHERE brand = :brand AND manufacturerUrl IS NOT NULL")
    suspend fun manufacturerUrlsFor(brand: String): List<String>

    @Query("SELECT * FROM catalog_watches WHERE id IN (:ids)")
    fun observeByIds(ids: List<String>): Flow<List<CatalogWatchEntity>>

    @Upsert
    suspend fun upsert(watch: CatalogWatchEntity)

    @Upsert
    suspend fun upsertAll(watches: List<CatalogWatchEntity>)

    @Query("SELECT id FROM catalog_watches WHERE source IN ('manufacturer', 'user')")
    suspend fun locallyEnrichedIds(): List<String>

    /** Watches added by the user, filled in from a brand's website or added as new releases: part of a backup. */
    @Query("SELECT * FROM catalog_watches WHERE source IN ('manufacturer', 'user', 'release')")
    suspend fun locallyEnriched(): List<CatalogWatchEntity>

    /**
     * Watches without a picture whose brand site hasn't been searched since [checkedBefore]: watches in the
     * collection or on the Wanted list first.
     */
    @Query(
        """SELECT * FROM catalog_watches
        WHERE (imageUrl IS NULL OR imageUrl = '') AND (imageCheckedAt IS NULL OR imageCheckedAt < :checkedBefore)
        ORDER BY (id IN (SELECT catalogId FROM collection_items WHERE catalogId IS NOT NULL)) DESC, brand, model
        LIMIT :limit""",
    )
    suspend fun missingImages(checkedBefore: Long, limit: Int): List<CatalogWatchEntity>

    /** Stores a picture found on the brand's site, and the page it came from if none was linked yet. */
    @Query(
        """UPDATE catalog_watches SET imageUrl = :imageUrl, imageCheckedAt = :at,
        manufacturerUrl = COALESCE(manufacturerUrl, :pageUrl) WHERE id = :id""",
    )
    suspend fun setManufacturerImage(id: String, imageUrl: String, pageUrl: String, at: Long)

    @Query("UPDATE catalog_watches SET imageCheckedAt = :at WHERE id = :id")
    suspend fun markImageChecked(id: String, at: Long)

    @Query("UPDATE collection_items SET catalogId = :to WHERE catalogId = :from")
    suspend fun relinkCollectionItems(from: String, to: String)

    @Query("UPDATE price_trackers SET catalogId = :to WHERE catalogId = :from")
    suspend fun relinkPriceTrackers(from: String, to: String)

    @Query("DELETE FROM catalog_watches WHERE id = :id")
    suspend fun deleteById(id: String)

    /** Replaces catalog entry [from] with [to]: whatever pointed at [from] now points at [to]. */
    @Transaction
    suspend fun retire(from: String, to: String) {
        relinkCollectionItems(from, to)
        relinkPriceTrackers(from, to)
        deleteById(from)
    }
}

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collection_items ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<CollectionItemEntity>>

    @Query("SELECT * FROM collection_items WHERE id = :id")
    fun observe(id: Long): Flow<CollectionItemEntity?>

    @Query("SELECT * FROM collection_items WHERE id = :id")
    suspend fun get(id: Long): CollectionItemEntity?

    @Query("SELECT * FROM collection_items WHERE catalogId = :catalogId")
    fun observeByCatalogId(catalogId: String): Flow<List<CollectionItemEntity>>

    @Query("SELECT * FROM collection_items WHERE catalogId = :catalogId ORDER BY id")
    suspend fun byCatalogId(catalogId: String): List<CollectionItemEntity>

    @Query("SELECT * FROM collection_items")
    suspend fun getAll(): List<CollectionItemEntity>

    @Insert
    suspend fun insert(item: CollectionItemEntity): Long

    @Upsert
    suspend fun upsert(item: CollectionItemEntity): Long

    @Delete
    suspend fun delete(item: CollectionItemEntity)

    @Query("UPDATE collection_items SET estimatedValue = :value, estimatedValueUpdatedAt = :at WHERE id = :id")
    suspend fun updateEstimatedValue(id: Long, value: Double, at: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWear(wear: WearEntity): Long

    @Query("DELETE FROM wear_log WHERE itemId = :itemId AND day = :day")
    suspend fun deleteWear(itemId: Long, day: Long)

    @Query("SELECT * FROM wear_log")
    fun observeWears(): Flow<List<WearEntity>>

    @Query("SELECT * FROM wear_log")
    suspend fun getAllWears(): List<WearEntity>

    @Insert
    suspend fun insertAll(items: List<CollectionItemEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWears(wears: List<WearEntity>)

    @Query("DELETE FROM wear_log")
    suspend fun deleteAllWears()

    @Query("DELETE FROM collection_items")
    suspend fun deleteAll()

    @Query("SELECT * FROM wear_log WHERE itemId = :itemId ORDER BY day DESC")
    fun observeWearsFor(itemId: Long): Flow<List<WearEntity>>

    // ---- Accuracy ----

    @Query("SELECT * FROM accuracy_readings WHERE itemId = :itemId ORDER BY takenAt DESC, id DESC")
    fun observeReadings(itemId: Long): Flow<List<AccuracyReadingEntity>>

    @Insert
    suspend fun insertReading(reading: AccuracyReadingEntity): Long

    @Query("DELETE FROM accuracy_readings WHERE id = :id")
    suspend fun deleteReading(id: Long)

    @Query("SELECT * FROM accuracy_readings")
    suspend fun getAllReadings(): List<AccuracyReadingEntity>

    @Insert
    suspend fun insertReadings(readings: List<AccuracyReadingEntity>)

    // ---- Receipts and warranty cards ----

    @Query("SELECT * FROM watch_documents WHERE itemId = :itemId ORDER BY addedAt")
    fun observeDocuments(itemId: Long): Flow<List<WatchDocumentEntity>>

    @Query("SELECT * FROM watch_documents ORDER BY itemId, addedAt")
    suspend fun getAllDocuments(): List<WatchDocumentEntity>

    @Insert
    suspend fun insertDocument(doc: WatchDocumentEntity): Long

    @Insert
    suspend fun insertDocuments(docs: List<WatchDocumentEntity>)

    @Query("DELETE FROM watch_documents WHERE id = :id")
    suspend fun deleteDocument(id: Long)
}

@Dao
interface PriceDao {
    @Query("SELECT * FROM price_trackers ORDER BY createdAt DESC")
    fun observeTrackers(): Flow<List<PriceTrackerEntity>>

    @Query("SELECT * FROM price_trackers WHERE id = :id")
    fun observeTracker(id: Long): Flow<PriceTrackerEntity?>

    @Query("SELECT * FROM price_trackers WHERE id = :id")
    suspend fun getTracker(id: Long): PriceTrackerEntity?

    @Query("SELECT * FROM price_trackers WHERE catalogId = :catalogId LIMIT 1")
    fun observeTrackerForCatalog(catalogId: String): Flow<PriceTrackerEntity?>

    @Query("SELECT * FROM price_trackers WHERE collectionItemId = :itemId LIMIT 1")
    fun observeTrackerForItem(itemId: Long): Flow<PriceTrackerEntity?>

    @Query("SELECT * FROM price_trackers WHERE catalogId = :catalogId LIMIT 1")
    suspend fun trackerForCatalog(catalogId: String): PriceTrackerEntity?

    @Query("SELECT * FROM price_trackers WHERE collectionItemId = :itemId LIMIT 1")
    suspend fun trackerForItem(itemId: Long): PriceTrackerEntity?

    @Query("SELECT * FROM price_trackers WHERE enabled = 1")
    suspend fun enabledTrackers(): List<PriceTrackerEntity>

    @Query("SELECT * FROM price_trackers")
    suspend fun allTrackers(): List<PriceTrackerEntity>

    @Insert
    suspend fun insertTrackers(trackers: List<PriceTrackerEntity>)

    @Query("SELECT * FROM price_history")
    suspend fun allHistory(): List<PricePointEntity>

    @Insert
    suspend fun insertPricePoints(points: List<PricePointEntity>)

    @Query("DELETE FROM price_offers")
    suspend fun deleteAllOffers()

    @Query("DELETE FROM price_history")
    suspend fun deleteAllHistory()

    @Query("DELETE FROM price_trackers")
    suspend fun deleteAllTrackers()

    @Insert
    suspend fun insertTracker(tracker: PriceTrackerEntity): Long

    @Upsert
    suspend fun upsertTracker(tracker: PriceTrackerEntity): Long

    @Delete
    suspend fun deleteTracker(tracker: PriceTrackerEntity)

    @Query("DELETE FROM price_trackers WHERE collectionItemId = :itemId")
    suspend fun deleteTrackersForItem(itemId: Long)

    @Query("UPDATE price_trackers SET collectionItemId = NULL WHERE collectionItemId = :itemId")
    suspend fun unlinkTrackersForItem(itemId: Long)

    /** Remembers the price a notification was actually shown for. */
    @Query("UPDATE price_trackers SET lastNotifiedPrice = :price WHERE id = :id")
    suspend fun markNotified(id: Long, price: Double)

    /**
     * Stores the result of a price check against the tracker as it is now, not as it was when the check
     * started, so edits made meanwhile (target, alerts, condition) are kept. Returns the tracker before and
     * after, or null if it was deleted during the check.
     */
    @Transaction
    suspend fun recordCheck(
        trackerId: Long,
        offers: List<PriceOfferEntity>,
        point: PricePointEntity?,
        update: (PriceTrackerEntity) -> PriceTrackerEntity,
    ): Pair<PriceTrackerEntity, PriceTrackerEntity>? {
        val current = getTracker(trackerId) ?: return null
        replaceOffers(trackerId, offers)
        point?.let { insertPricePoint(it) }
        val updated = update(current)
        upsertTracker(updated)
        return current to updated
    }

    @Query("SELECT * FROM price_offers WHERE trackerId = :trackerId ORDER BY reputable DESC, price ASC")
    fun observeOffers(trackerId: Long): Flow<List<PriceOfferEntity>>

    @Query("SELECT * FROM price_offers ORDER BY price ASC")
    fun observeAllOffers(): Flow<List<PriceOfferEntity>>

    @Query("DELETE FROM price_offers WHERE trackerId = :trackerId")
    suspend fun clearOffers(trackerId: Long)

    @Insert
    suspend fun insertOffers(offers: List<PriceOfferEntity>)

    @Transaction
    suspend fun replaceOffers(trackerId: Long, offers: List<PriceOfferEntity>) {
        clearOffers(trackerId)
        insertOffers(offers)
    }

    @Insert
    suspend fun insertPricePoint(point: PricePointEntity)

    @Query("SELECT * FROM price_history WHERE trackerId = :trackerId ORDER BY timestamp ASC")
    fun observeHistory(trackerId: Long): Flow<List<PricePointEntity>>

    @Query("SELECT * FROM price_history ORDER BY timestamp ASC")
    fun observeAllHistory(): Flow<List<PricePointEntity>>
}

@Dao
interface FriendDao {
    @Query("SELECT * FROM friends ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<FriendEntity>>

    @Query("SELECT * FROM friends WHERE id = :id")
    fun observe(id: Long): Flow<FriendEntity?>

    @Query("SELECT * FROM friends")
    suspend fun all(): List<FriendEntity>

    @Query("SELECT * FROM friends WHERE shareId = :shareId")
    suspend fun byShareId(shareId: String): FriendEntity?

    @Insert
    suspend fun insert(friend: FriendEntity): Long

    @Update
    suspend fun update(friend: FriendEntity)

    @Query("DELETE FROM friends WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface NewsDao {
    @Query("SELECT * FROM news_articles ORDER BY publishedAt DESC LIMIT :limit")
    fun observeLatest(limit: Int = 300): Flow<List<NewsArticleEntity>>

    /** Every saved story, however old: bookmarks are kept out of [observeLatest]'s window and pruning. */
    @Query("SELECT * FROM news_articles WHERE isBookmarked = 1 ORDER BY publishedAt DESC")
    fun observeBookmarked(): Flow<List<NewsArticleEntity>>

    @Query("SELECT id FROM news_articles")
    suspend fun allIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(articles: List<NewsArticleEntity>): List<Long>

    @Query("UPDATE news_articles SET isRead = 1 WHERE id = :id")
    suspend fun markRead(id: String)

    @Query("UPDATE news_articles SET isBookmarked = :bookmarked WHERE id = :id")
    suspend fun setBookmarked(id: String, bookmarked: Boolean)

    @Query("SELECT * FROM news_articles WHERE isBookmarked = 1")
    suspend fun bookmarked(): List<NewsArticleEntity>

    @Query("UPDATE news_articles SET isBookmarked = 0 WHERE isBookmarked = 1")
    suspend fun clearBookmarks()

    @Upsert
    suspend fun upsertAll(articles: List<NewsArticleEntity>)

    @Query("UPDATE news_articles SET notified = 1 WHERE id IN (:ids)")
    suspend fun markNotified(ids: List<String>)

    @Query("DELETE FROM news_articles WHERE feedId LIKE :pattern OR sourceName LIKE :pattern OR url LIKE :pattern")
    suspend fun deleteFromSource(pattern: String)

    @Query("DELETE FROM news_articles WHERE isBookmarked = 0 AND publishedAt < :before")
    suspend fun pruneOlderThan(before: Long)
}
