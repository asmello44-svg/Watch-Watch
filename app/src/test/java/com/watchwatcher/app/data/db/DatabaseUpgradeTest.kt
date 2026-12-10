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
        val schema = Json.parseToJsonElement(File("schemas/com.watchwatcher.app.data.db.WatchDatabase/1.json").readText())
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
            db.execSQL(
                "INSERT INTO catalog_watches (id, brand, model, reference, complications, extraSpecs, source, searchText, updatedAt) " +
                    "VALUES ('rolex-explorer-224270', 'Rolex', 'Explorer', '224270', '[]', '{}', 'bundled', 'rolex explorer 224270', 1)",
            )
            db.execSQL(
                "INSERT INTO collection_items (catalogId, brand, model, reference, status, hasBox, hasPapers, addedAt) " +
                    "VALUES ('rolex-explorer-224270', 'Rolex', 'Explorer', '224270', 'OWNED', 1, 1, 1)",
            )
            db.version = 1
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
}
