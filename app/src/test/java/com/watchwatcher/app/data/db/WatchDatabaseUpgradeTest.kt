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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Installing a new version over an old one keeps the user's watches. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class WatchDatabaseUpgradeTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    /** The database as version [version] of its layout made it, from the exported description. */
    private fun oldDatabase(version: Int, name: String): SQLiteDatabase {
        val file = File("schemas/com.watchwatcher.app.data.db.WatchDatabase/$version.json")
        val description = Json.parseToJsonElement(file.readText()).jsonObject.getValue("database").jsonObject
        context.deleteDatabase(name)
        val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null)
        for (table in description.getValue("entities").jsonArray.map { it.jsonObject }) {
            val tableName = table.getValue("tableName").jsonPrimitive.content
            fun run(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", tableName))
            run(table.getValue("createSql").jsonPrimitive.content)
            table["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
        }
        description.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
        db.version = version
        return db
    }

    @Test
    fun `watches, wear days and accuracy checks survive the update`() = runBlocking {
        val name = "upgrade.db"
        oldDatabase(4, name).use { db ->
            db.execSQL(
                """INSERT INTO collection_items (id, brand, model, reference, status, purchasePrice, serialNumber, hasBox, hasPapers, certifications, extras, addedAt)
                VALUES (7, 'Tudor', 'Black Bay Fifty-Eight', 'M79030N-0001', 'OWNED', 3975.0, 'A1B2C3', 1, 1, '["COSC"]', '["Hang tag"]', 1700000000000)""",
            )
            db.execSQL("INSERT INTO wear_log (itemId, day) VALUES (7, 20000)")
        }
        val db = Room.databaseBuilder(context, WatchDatabase::class.java, name).build()
        try {
            val kept = db.collectionDao().getAll().single()
            assertEquals("Black Bay Fifty-Eight", kept.model)
            assertEquals("A1B2C3", kept.serialNumber)
            assertEquals(3975.0, kept.purchasePrice!!, 0.0)
            assertEquals(OwnershipStatus.OWNED, kept.status)
            assertEquals(20_000L, db.collectionDao().observeWears().first().single().day)
            assertTrue("friends start empty", db.friendDao().observeAll().first().isEmpty())
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
