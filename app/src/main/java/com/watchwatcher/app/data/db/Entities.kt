package com.watchwatcher.app.data.db

import com.watchwatcher.app.data.price.Condition
import com.watchwatcher.app.data.price.percentOff
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * A reference entry in the watch database. Entries come from the bundled seed catalog,
 * the remote community catalog, the manufacturer's website, or the user.
 */
@Serializable
@Entity(
    tableName = "catalog_watches",
    // No index on searchText: searches look inside it, which an index can't help with, and it slows every update.
    indices = [Index("brand")],
)
data class CatalogWatchEntity(
    @PrimaryKey val id: String,
    val brand: String,
    val family: String? = null,
    val model: String,
    val reference: String,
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
    val extraSpecs: Map<String, String> = emptyMap(),
    val source: String = SOURCE_BUNDLED,
    val searchText: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val specsFetchedAt: Long? = null,
    /** When the brand's website was last searched for a picture of this watch (found or not). */
    val imageCheckedAt: Long? = null,
) {
    val displayName: String get() = "$brand $model"

    companion object {
        const val SOURCE_BUNDLED = "bundled"
        const val SOURCE_REMOTE = "remote"
        const val SOURCE_MANUFACTURER = "manufacturer"
        const val SOURCE_USER = "user"
        /** Found by the new-release check in the brand's own store. */
        const val SOURCE_RELEASE = "release"
    }
}

enum class OwnershipStatus { OWNED, WISHLIST, SOLD }

/** A watch the user owns, wants, or has sold. */
@Serializable
@Entity(
    tableName = "collection_items",
    indices = [Index("catalogId"), Index("status")],
)
data class CollectionItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val catalogId: String? = null,
    val brand: String,
    val model: String,
    val reference: String = "",
    val nickname: String? = null,
    val status: OwnershipStatus = OwnershipStatus.OWNED,
    val purchaseDate: Long? = null,
    val purchasePrice: Double? = null,
    val purchasedFrom: String? = null,
    /** How it was bought: "Authorized dealer", "Private sale"… (see Provenance.CHANNELS). */
    val purchaseChannel: String? = null,
    val soldPrice: Double? = null,
    val serialNumber: String? = null,
    val condition: String? = null,
    val hasBox: Boolean = false,
    val hasPapers: Boolean = false,
    /** The date on the warranty card or papers (epoch millis). */
    val papersDate: Long? = null,
    /** Certificates that vouch for it: certified pre-owned, chronometer certificate… */
    @ColumnInfo(defaultValue = "[]") val certifications: List<String> = emptyList(),
    /** What else came with it: hang tags, extra links, a spare strap… */
    @ColumnInfo(defaultValue = "[]") val extras: List<String> = emptyList(),
    val lastServiceDate: Long? = null,
    val serviceIntervalYears: Int? = 5,
    /** When the manufacturer's warranty runs out (epoch millis). */
    val warrantyUntil: Long? = null,
    val notes: String? = null,
    val imageUri: String? = null,
    val estimatedValue: Double? = null,
    val estimatedValueUpdatedAt: Long? = null,
    val addedAt: Long = System.currentTimeMillis(),
) {
    val displayName: String get() = nickname?.takeIf { it.isNotBlank() } ?: "$brand $model"
}

/** A friend's watches, as they last shared them. [watches] is a [com.watchwatcher.app.data.share.FriendList] as JSON. */
@Serializable
@Entity(tableName = "friends", indices = [Index(value = ["shareId"], unique = true)])
data class FriendEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Made up by the friend's app, so a newer list replaces their older one. */
    val shareId: String,
    val name: String,
    val watches: String,
    val sharedAt: Long,
    val addedAt: Long = System.currentTimeMillis(),
)

/** One day a watch was worn ("wrist time"). */
@Serializable
@Entity(
    tableName = "wear_log",
    foreignKeys = [
        ForeignKey(
            entity = CollectionItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["itemId", "day"], unique = true)],
)
data class WearEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    /** Epoch day (days since 1970-01-01, local time). */
    val day: Long,
)

enum class ConditionFilter { ANY, NEW, PRE_OWNED }

/** A watch whose market price is monitored in the background. */
@Serializable
@Entity(tableName = "price_trackers", indices = [Index("catalogId")])
data class PriceTrackerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val catalogId: String? = null,
    val collectionItemId: Long? = null,
    val brand: String,
    val model: String,
    val reference: String = "",
    /** Free-text query used against marketplaces; defaults to brand + reference. */
    val query: String,
    val targetPrice: Double? = null,
    val notifyOnAnyDrop: Boolean = true,
    val notifyOnSale: Boolean = true,
    val condition: ConditionFilter = ConditionFilter.ANY,
    /** Specific product/listing pages that are re-checked for their current price. */
    val trackedUrls: List<String> = emptyList(),
    val currency: String = "USD",
    val enabled: Boolean = true,
    val lastBestPrice: Double? = null,
    val lastBestSource: String? = null,
    val lastBestUrl: String? = null,
    val lastMedianPrice: Double? = null,
    val lowestEverPrice: Double? = null,
    val lastNotifiedPrice: Double? = null,
    val lastCheckedAt: Long? = null,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val displayName: String get() = "$brand $model"
}

/** A single offer found for a tracker during the last check. */
@Entity(
    tableName = "price_offers",
    foreignKeys = [
        ForeignKey(
            entity = PriceTrackerEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("trackerId")],
)
data class PriceOfferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackerId: Long,
    val sourceId: String,
    val sourceName: String,
    val seller: String?,
    val title: String,
    val price: Double,
    val originalPrice: Double? = null,
    val currency: String,
    val condition: String? = null,
    val url: String,
    val imageUrl: String? = null,
    val reputable: Boolean,
    val reputationNote: String? = null,
    val fetchedAt: Long = System.currentTimeMillis(),
) {
    val discountPercent: Int?
        get() = percentOff(price, originalPrice)
    val isPreOwned: Boolean get() = Condition.isPreOwned(condition)
}

/** Aggregated price for a tracker at a point in time, used for history charts. */
@Serializable
@Entity(
    tableName = "price_history",
    foreignKeys = [
        ForeignKey(
            entity = PriceTrackerEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("trackerId")],
)
data class PricePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackerId: Long,
    val timestamp: Long,
    val bestPrice: Double,
    val medianPrice: Double?,
    val offerCount: Int,
)

enum class NewsCategory { LAUNCH, REVIEW, INDUSTRY, AUCTION, EVENT, OTHER }

@Serializable
@Entity(tableName = "news_articles", indices = [Index("publishedAt"), Index("category")])
data class NewsArticleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val sourceName: String,
    val feedId: String,
    val summary: String? = null,
    val imageUrl: String? = null,
    val publishedAt: Long,
    val category: NewsCategory = NewsCategory.OTHER,
    val fetchedAt: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val isBookmarked: Boolean = false,
    val notified: Boolean = false,
)
