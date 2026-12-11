package com.watchwatcher.app.data.collection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.core.graphics.scale
import com.watchwatcher.app.data.db.CollectionDao
import com.watchwatcher.app.data.db.DocumentKind
import com.watchwatcher.app.data.db.WatchDocumentEntity
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Photos of receipts, warranty cards and certificates. Each picked photo is copied into the app's own files
 * (scaled to a sensible size), so it stays readable after the original is moved or deleted from the gallery.
 */
class WatchDocuments(
    private val context: Context,
    private val dao: CollectionDao,
    private val root: File = File(context.filesDir, DIR),
) {

    val dir: File get() = root.apply { mkdirs() }

    fun observe(itemId: Long) = dao.observeDocuments(itemId)
    suspend fun all(): List<WatchDocumentEntity> = dao.getAllDocuments()
    fun file(doc: WatchDocumentEntity) = File(dir, doc.fileName)

    /** Copies the picked image into the app and records it. Returns null if the image couldn't be read. */
    suspend fun add(itemId: Long, kind: DocumentKind, source: Uri): Long? = withContext(Dispatchers.IO) {
        val bitmap = runCatching { decode(source, MAX_EDGE_PX) }.getOrNull() ?: return@withContext null
        val name = "${UUID.randomUUID()}.jpg"
        val ok = runCatching {
            File(dir, name).outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
        }.getOrDefault(false)
        bitmap.recycle()
        if (!ok) return@withContext null
        dao.insertDocument(WatchDocumentEntity(itemId = itemId, kind = kind, fileName = name))
    }

    suspend fun delete(doc: WatchDocumentEntity) = withContext(Dispatchers.IO) {
        dao.deleteDocument(doc.id)
        file(doc).delete()
    }

    /** Deletes stored photos no longer linked to a watch (for example after the watch was removed). */
    suspend fun removeOrphans() = withContext(Dispatchers.IO) {
        val keep = dao.getAllDocuments().map { it.fileName }.toSet()
        dir.listFiles()?.filter { it.isFile && it.name !in keep }?.forEach { it.delete() }
    }

    /** A scaled-down copy for thumbnails and reports, or null if the file is gone. */
    suspend fun bitmap(doc: WatchDocumentEntity, maxEdgePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val f = file(doc)
        if (!f.exists()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx) }
        BitmapFactory.decodeFile(f.path, opts)?.let { fitWithin(it, maxEdgePx) }
    }

    private fun decode(uri: Uri, maxEdge: Int): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder applies the photo's rotation, so receipts shot sideways come out upright.
            // If it can't read the file, BitmapFactory below still might.
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val scale = maxEdge.toFloat() / max(w, h)
                    if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                }
            }.getOrNull()?.let { return it }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxEdge) }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }?.let { fitWithin(it, maxEdge) }
    }

    companion object {
        const val DIR = "documents"
        private const val MAX_EDGE_PX = 2400
        private const val JPEG_QUALITY = 85

        /**
         * Decoding at a power-of-two sample keeps the photo at least [maxEdge] on its long side (up to
         * nearly twice that), so it's scaled down the rest of the way afterwards.
         */
        fun fitWithin(bitmap: Bitmap, maxEdge: Int): Bitmap {
            val long = max(bitmap.width, bitmap.height)
            if (long <= maxEdge) return bitmap
            val scale = maxEdge.toFloat() / long
            val scaled = bitmap.scale((bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1))
            if (scaled !== bitmap) bitmap.recycle()
            return scaled
        }

        fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
            var sample = 1
            while (max(width, height) / (sample * 2) >= maxEdge) sample *= 2
            return sample
        }
    }
}
