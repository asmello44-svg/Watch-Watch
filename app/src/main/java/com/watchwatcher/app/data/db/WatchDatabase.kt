package com.watchwatcher.app.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class Converters {
    private val json = Json { ignoreUnknownKeys = true }
    private val listSerializer = ListSerializer(String.serializer())
    private val mapSerializer = MapSerializer(String.serializer(), String.serializer())

    @TypeConverter
    fun listToString(value: List<String>): String = json.encodeToString(listSerializer, value)

    @TypeConverter
    fun stringToList(value: String): List<String> =
        runCatching { json.decodeFromString(listSerializer, value) }.getOrDefault(emptyList())

    @TypeConverter
    fun mapToString(value: Map<String, String>): String = json.encodeToString(mapSerializer, value)

    @TypeConverter
    fun stringToMap(value: String): Map<String, String> =
        runCatching { json.decodeFromString(mapSerializer, value) }.getOrDefault(emptyMap())
}

@Database(
    entities = [
        CatalogWatchEntity::class,
        CollectionItemEntity::class,
        WearEntity::class,
        PriceTrackerEntity::class,
        PriceOfferEntity::class,
        PricePointEntity::class,
        NewsArticleEntity::class,
        AccuracyReadingEntity::class,
        WatchDocumentEntity::class,
        FriendEntity::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), // catalog_watches.imageCheckedAt
        AutoMigration(from = 2, to = 3), // accuracy readings, receipts & warranty cards, collection_items.warrantyUntil
        AutoMigration(from = 3, to = 4), // collection_items: how it was bought, papers date, certifications, extras
        AutoMigration(from = 4, to = 5), // friends and the watches they shared; the unused searchText index is gone
    ],
)
@TypeConverters(Converters::class)
abstract class WatchDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
    abstract fun collectionDao(): CollectionDao
    abstract fun priceDao(): PriceDao
    abstract fun newsDao(): NewsDao
    abstract fun friendDao(): FriendDao

    companion object {
        fun build(context: Context): WatchDatabase =
            Room.databaseBuilder(context, WatchDatabase::class.java, "watchwatcher.db")
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
    }
}
