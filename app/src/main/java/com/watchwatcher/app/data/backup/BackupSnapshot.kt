package com.watchwatcher.app.data.backup

import androidx.room.withTransaction
import com.watchwatcher.app.data.db.AccuracyReadingEntity
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.FriendEntity
import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PricePointEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.db.WearEntity
import com.watchwatcher.app.data.settings.BackupSettings
import com.watchwatcher.app.data.settings.SettingsRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/** Everything a Google backup holds. Offers found by price checks are left out: the next check finds them again. */
@Serializable
data class BackupSnapshot(
    val format: Int = FORMAT,
    val createdAt: Long = 0,
    val items: List<CollectionItemEntity> = emptyList(),
    val wears: List<WearEntity> = emptyList(),
    /** Accuracy checks. Photos of receipts and warranty cards stay on the device (and in Android's own backup). */
    val readings: List<AccuracyReadingEntity> = emptyList(),
    val trackers: List<PriceTrackerEntity> = emptyList(),
    val priceHistory: List<PricePointEntity> = emptyList(),
    /** Watches added by hand or filled in from a brand's website, which the watch database can't bring back. */
    val myWatches: List<CatalogWatchEntity> = emptyList(),
    val savedNews: List<NewsArticleEntity> = emptyList(),
    /** Lists friends shared. Restoring adds them to the ones already here. */
    val friends: List<FriendEntity> = emptyList(),
    val settings: BackupSettings = BackupSettings(),
) {
    val counts: BackupCounts
        get() = BackupCounts(
            owned = items.count { it.status == OwnershipStatus.OWNED },
            wanted = items.count { it.status == OwnershipStatus.WISHLIST },
            sold = items.count { it.status == OwnershipStatus.SOLD },
            trackers = trackers.size,
        )

    /** Nothing the user made: a fresh install, safe to fill from a backup without asking. */
    val hasNoUserData: Boolean get() = items.isEmpty() && trackers.isEmpty() && myWatches.none { it.source == CatalogWatchEntity.SOURCE_USER }

    companion object {
        const val FORMAT = 1
    }
}

data class BackupCounts(val owned: Int, val wanted: Int, val sold: Int, val trackers: Int) {
    val watches: Int get() = owned + wanted + sold

    fun describe(): String = buildList {
        if (owned > 0) add(plural(owned, "watch", "watches") + " owned")
        if (wanted > 0) add("$wanted wanted")
        if (sold > 0) add("$sold sold")
        if (trackers > 0) add(plural(trackers, "price tracker", "price trackers"))
    }.joinToString(", ").ifEmpty { "no watches" }

    private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
}

/** Turns the app's data into a [BackupSnapshot] and back. */
class BackupSnapshots(private val db: WatchDatabase, private val settings: SettingsRepository) {

    suspend fun export(now: Long = System.currentTimeMillis()): BackupSnapshot = BackupSnapshot(
        createdAt = now,
        items = db.collectionDao().getAll().sortedBy { it.id },
        wears = db.collectionDao().getAllWears().sortedBy { it.id },
        readings = db.collectionDao().getAllReadings().sortedBy { it.id },
        trackers = db.priceDao().allTrackers().sortedBy { it.id },
        priceHistory = db.priceDao().allHistory().sortedBy { it.id },
        myWatches = db.catalogDao().locallyEnriched().sortedBy { it.id },
        savedNews = db.newsDao().bookmarked().sortedBy { it.id },
        friends = db.friendDao().all().sortedBy { it.id },
        settings = settings.backupSettings(),
    )

    /**
     * Replaces this device's watches, price tracking, saved stories and settings with [snapshot].
     * Watch and tracker ids are kept, so wear days, price history and links between them stay intact.
     */
    suspend fun restore(snapshot: BackupSnapshot) {
        require(snapshot.format <= BackupSnapshot.FORMAT) { "This backup was made by a newer version of Watch-Watcher. Update the app first." }
        val itemIds = snapshot.items.map { it.id }.toSet()
        val trackerIds = snapshot.trackers.map { it.id }.toSet()
        db.withTransaction {
            val collection = db.collectionDao()
            val prices = db.priceDao()
            // Receipt and warranty photos live only on this device. Keep each one with its watch when the backup
            // has the same watch under the same id; deleting the watches below would otherwise drop them.
            val before = collection.getAll().associateBy { it.id }
            val keptDocuments = collection.getAllDocuments().filter { doc ->
                val local = before[doc.itemId]
                val restored = snapshot.items.firstOrNull { it.id == doc.itemId }
                local != null && restored != null && local.brand == restored.brand && local.model == restored.model
            }
            collection.deleteAllWears()
            collection.deleteAll()
            prices.deleteAllOffers()
            prices.deleteAllHistory()
            prices.deleteAllTrackers()

            if (snapshot.myWatches.isNotEmpty()) db.catalogDao().upsertAll(snapshot.myWatches)
            collection.insertAll(snapshot.items.map { it.copy(imageUri = it.imageUri?.takeIf(::isPortable)) })
            collection.insertWears(snapshot.wears.filter { it.itemId in itemIds }.map { it.copy(id = 0) })
            collection.insertReadings(snapshot.readings.filter { it.itemId in itemIds }.map { it.copy(id = 0) })
            if (keptDocuments.isNotEmpty()) collection.insertDocuments(keptDocuments.map { it.copy(id = 0) })
            prices.insertTrackers(snapshot.trackers.map { t -> t.copy(collectionItemId = t.collectionItemId?.takeIf { it in itemIds }) })
            prices.insertPricePoints(snapshot.priceHistory.filter { it.trackerId in trackerIds }.map { it.copy(id = 0) })

            snapshot.friends.forEach { f ->
                val here = db.friendDao().byShareId(f.shareId)
                if (here == null) db.friendDao().insert(f.copy(id = 0)) else if (here.sharedAt < f.sharedAt) db.friendDao().update(f.copy(id = here.id))
            }

            val news = db.newsDao()
            news.clearBookmarks()
            if (snapshot.savedNews.isNotEmpty()) news.upsertAll(snapshot.savedNews.map { it.copy(isBookmarked = true) })
        }
        settings.restoreSettings(snapshot.settings)
    }

    companion object {
        // Every value is written out, nulls and defaults included, so a backup restores the same data even if a
        // later version of the app changes a default.
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            coerceInputValues = true
        }

        fun encode(snapshot: BackupSnapshot): String = json.encodeToString(BackupSnapshot.serializer(), snapshot)

        fun decode(text: String): BackupSnapshot = json.decodeFromString(BackupSnapshot.serializer(), text)

        /** Identifies the content, ignoring when the snapshot was taken, so unchanged data isn't uploaded again. */
        fun fingerprint(snapshot: BackupSnapshot): String =
            MessageDigest.getInstance("SHA-256").digest(encode(snapshot.copy(createdAt = 0)).toByteArray())
                .joinToString("") { "%02x".format(it) }

        /**
         * Photos picked from the gallery are links that only work on the device and install that picked them,
         * so they aren't restored; the watch shows its catalog picture instead.
         */
        fun isPortable(uri: String): Boolean = uri.startsWith("https://") || uri.startsWith("http://")
    }
}
