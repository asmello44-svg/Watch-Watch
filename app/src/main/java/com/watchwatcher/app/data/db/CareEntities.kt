package com.watchwatcher.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * One accuracy check of a watch against network time: how far ahead (positive) or behind (negative) the watch
 * was at [takenAt]. A reading that [startsRun] begins a new measurement (the watch was just set or serviced).
 */
@Serializable
@Entity(
    tableName = "accuracy_readings",
    foreignKeys = [
        ForeignKey(entity = CollectionItemEntity::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("itemId")],
)
data class AccuracyReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    /** The reference time when the seconds hand reached 12 (epoch millis). */
    val takenAt: Long,
    /** Watch time minus reference time, in milliseconds. */
    val offsetMs: Long,
    val startsRun: Boolean = false,
    /** Where the reference time came from: [SOURCE_NETWORK] or [SOURCE_PHONE]. */
    val source: String = SOURCE_NETWORK,
) {
    companion object {
        const val SOURCE_NETWORK = "network"
        const val SOURCE_PHONE = "phone"
    }
}

enum class DocumentKind(val label: String) {
    RECEIPT("Receipt"),
    WARRANTY("Warranty card"),
    CERTIFICATE("Certificate"),
    OTHER("Document"),
}

/** A photo of a receipt, warranty card or other paperwork, stored in the app's own files. */
@Entity(
    tableName = "watch_documents",
    foreignKeys = [
        ForeignKey(entity = CollectionItemEntity::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("itemId")],
)
data class WatchDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    val kind: DocumentKind,
    /** File name inside the app's documents folder. */
    val fileName: String,
    val addedAt: Long = System.currentTimeMillis(),
)
