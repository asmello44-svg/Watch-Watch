package com.watchwatcher.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Phones already have a version 1 database: the new version must open it and keep everything in it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class DatabaseUpgradeTest {

    @Test
    fun `a database from the first release opens with its data intact`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "upgrade-test.db"
        context.deleteDatabase(name)

        // Create the version 1 schema exactly as Room exported it, with a watch in the collection.
        createOldDatabase(context, name, version = 1) { db ->
            db.execSQL(
                "INSERT INTO catalog_watches (id, brand, model, reference, complications, extraSpecs, source, searchText, updatedAt) " +
                    "VALUES ('rolex-explorer-224270', 'Rolex', 'Explorer', '224270', '[]', '{}', 'bundled', 'rolex explorer 224270', 1)",
            )
            db.execSQL(
                "INSERT INTO collection_items (catalogId, brand, model, reference, status, hasBox, hasPapers, addedAt) " +
                    "VALUES ('rolex-explorer-224270', 'Rolex', 'Explorer', '224270', 'OWNED', 1, 1, 1)",
            )
        }

        val room = Room.databaseBuilder(context, WatchDatabase::class.java, name).allowMainThreadQueries().build()
        try {
            val watch = room.catalogDao().get("rolex-explorer-224270")!!
            assertEquals("Explorer", watch.model)
            assertNull(watch.imageCheckedAt)
            assertEquals(listOf("Explorer"), room.collectionDao().observeAll().first().map { it.model })
            assertEquals(listOf("rolex-explorer-224270"), room.catalogDao().missingImages(checkedBefore = Long.MAX_VALUE, limit = 5).map { it.id })
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun `a version 2 database gains accuracy checks, receipts and warranty dates`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "upgrade-test-2.db"
        context.deleteDatabase(name)
        createOldDatabase(context, name, version = 2) { db ->
            db.execSQL(
                "INSERT INTO collection_items (id, brand, model, reference, status, hasBox, hasPapers, addedAt) " +
                    "VALUES (7, 'Tudor', 'Black Bay 58', '', 'OWNED', 1, 0, 1)",
            )
        }

        val room = Room.databaseBuilder(context, WatchDatabase::class.java, name).allowMainThreadQueries().build()
        try {
            val dao = room.collectionDao()
            val item = dao.get(7)!!
            assertEquals("Black Bay 58", item.model)
            assertNull(item.warrantyUntil)
            dao.upsert(item.copy(warrantyUntil = 1_900_000_000_000))
            assertEquals(1_900_000_000_000, dao.get(7)!!.warrantyUntil)
            dao.insertReading(AccuracyReadingEntity(itemId = 7, takenAt = 1, offsetMs = 2_000, startsRun = true))
            dao.insertDocument(WatchDocumentEntity(itemId = 7, kind = DocumentKind.RECEIPT, fileName = "r.jpg"))
            assertEquals(1, dao.getAllReadings().size)
            assertEquals(1, dao.getAllDocuments().size)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun `a version 3 database gains purchase channel, papers date, certifications and extras`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "upgrade-test-3.db"
        context.deleteDatabase(name)
        createOldDatabase(context, name, version = 3) { db ->
            db.execSQL(
                "INSERT INTO collection_items (id, brand, model, reference, status, purchasedFrom, serialNumber, hasBox, hasPapers, addedAt) " +
                    "VALUES (9, 'Omega', 'Speedmaster', '310.30.42.50.01.001', 'OWNED', 'Henne Jewelers', 'S123', 1, 1, 1)",
            )
        }

        val room = Room.databaseBuilder(context, WatchDatabase::class.java, name).allowMainThreadQueries().build()
        try {
            val dao = room.collectionDao()
            val item = dao.get(9)!!
            assertEquals("Henne Jewelers", item.purchasedFrom)
            assertEquals("S123", item.serialNumber)
            assertNull(item.purchaseChannel)
            assertNull(item.papersDate)
            assertEquals(emptyList<String>(), item.certifications)
            assertEquals(emptyList<String>(), item.extras)
            dao.upsert(
                item.copy(
                    purchaseChannel = "Authorized dealer", papersDate = 1_700_000_000_000,
                    certifications = listOf("Master Chronometer (METAS)"), extras = listOf("Hang tags", "Extra links"),
                ),
            )
            val saved = dao.get(9)!!
            assertEquals("Authorized dealer", saved.purchaseChannel)
            assertEquals(1_700_000_000_000, saved.papersDate)
            assertEquals(listOf("Master Chronometer (METAS)"), saved.certifications)
            assertEquals(listOf("Hang tags", "Extra links"), saved.extras)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun `a version 4 database gains friends`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "upgrade-test-4.db"
        context.deleteDatabase(name)
        createOldDatabase(context, name, version = 4) { db ->
            db.execSQL(
                "INSERT INTO collection_items (id, brand, model, reference, status, hasBox, hasPapers, addedAt, certifications, extras) " +
                    "VALUES (3, 'Oris', 'Aquis', '', 'OWNED', 1, 1, 1, '[]', '[]')",
            )
        }
        val room = Room.databaseBuilder(context, WatchDatabase::class.java, name).allowMainThreadQueries().build()
        try {
            assertEquals("Aquis", room.collectionDao().get(3)!!.model)
            room.friendDao().insert(FriendEntity(shareId = "a1", name = "Alex", watches = "{}", sharedAt = 1))
            assertEquals("Alex", room.friendDao().all().single().name)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    /** Builds a database file with an older schema, exactly as Room exported it, then lets [fill] add rows. */
    private fun createOldDatabase(context: Context, name: String, version: Int, fill: (SQLiteDatabase) -> Unit) {
        val schema = Json.parseToJsonElement(File("schemas/com.watchwatcher.app.data.db.WatchDatabase/$version.json").readText())
            .jsonObject["database"]!!.jsonObject
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema["entities"]!!.jsonArray.forEach { e ->
                val table = e.jsonObject["tableName"]!!.jsonPrimitive.content
                db.execSQL(e.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                e.jsonObject["indices"]?.jsonArray?.forEach { i ->
                    db.execSQL(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
            schema["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            fill(db)
            db.version = version
        }
    }
}
