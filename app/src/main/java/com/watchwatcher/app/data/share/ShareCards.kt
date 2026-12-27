package com.watchwatcher.app.data.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.watchwatcher.app.data.net.PictureUrls
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A picture ready to send, and the file other apps read it from. */
class SharePicture(val bitmap: Bitmap, val uri: Uri)

/** Draws the pictures the app shares: a card for one watch, a grid for a list, and "which one?" for two. */
class ShareCards(private val context: Context) {

    suspend fun watch(w: SharedWatch): SharePicture = save(drawWatch(w, load(w.photo, PHOTO_PX)), "watch")

    suspend fun list(title: String, subtitle: String, watches: List<SharedWatch>): SharePicture {
        val shown = watches.take(GRID_MAX)
        val photos = coroutineScope { shown.map { async { load(it.photo, TILE_PX) } }.awaitAll() }
        return save(drawList(title, subtitle, shown, photos, more = watches.size - shown.size), "watches")
    }

    suspend fun versus(a: SharedWatch, b: SharedWatch): SharePicture {
        val (pa, pb) = coroutineScope { listOf(a, b).map { async { load(it.photo, PHOTO_PX) } }.awaitAll() }
        return save(drawVersus(a, b, pa, pb), "which-one")
    }

    private suspend fun load(source: String?, px: Int): Bitmap? = source?.takeIf { it.isNotBlank() }?.let {
        withTimeoutOrNull(PHOTO_WAIT_MS) {
            runCatching {
                val request = ImageRequest.Builder(context).data(PictureUrls.sized(it, px) ?: it).size(px).allowHardware(false).build()
                (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            }.getOrNull()
        }
    }

    private suspend fun save(picture: Bitmap, name: String): SharePicture = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shares").apply { mkdirs() }
        // An app that was just given a picture may still be reading it, so only older ones go.
        val now = System.currentTimeMillis()
        dir.listFiles()?.filter { now - it.lastModified() > KEEP_MS }?.forEach { it.delete() }
        val file = File(dir, "$name-$now.png")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        SharePicture(picture, FileProvider.getUriForFile(context, "${context.packageName}.files", file))
    }

    internal suspend fun drawWatch(w: SharedWatch, photo: Bitmap?): Bitmap = draw(W, 1350) { c ->
        val panel = RectF(M, M, W - M, 830f)
        photoPanel(c, panel, photo, w.brand)
        // The code sits in the lower right corner; the words keep clear of it.
        val code = RectF(W - M - QR, 1350 - M - QR, W - M, 1350 - M)
        var y = 884f
        y = text(c, w.brand.uppercase(), M, y, W - 2 * M, brandPaint(34f), 1) + 10
        y = text(c, w.model, M, y, W - 2 * M, titlePaint(58f), 2) + 14
        if (w.facts.isNotBlank()) y = text(c, w.facts, M, y, code.left - M - 40, bodyPaint(34f), 1) + 8
        if (w.reference.isNotBlank()) text(c, "Ref. ${w.reference}", M, y, code.left - M - 40, bodyPaint(30f, SOFT), 1)
        qr(c, code, WatchLinks.forQr(w))
        signature(c, 1350 - M)
    }

    internal suspend fun drawList(title: String, subtitle: String, watches: List<SharedWatch>, photos: List<Bitmap?>, more: Int): Bitmap {
        val columns = if (watches.size <= 4) 2 else 3
        val gap = 28f
        val tile = (W - 2 * M - gap * (columns - 1)) / columns
        val rows = (watches.size + columns - 1) / columns
        val top = 250f
        val row = tile + 118
        val height = (top + rows * row + 110).toInt()
        return draw(W, height) { c ->
            val y = text(c, title, M, M, W - 2 * M, titlePaint(62f), 1)
            text(c, subtitle + if (more > 0) " · showing ${watches.size}" else "", M, y + 6, W - 2 * M, bodyPaint(34f), 1)
            watches.forEachIndexed { i, w ->
                val x = M + (i % columns) * (tile + gap)
                val t = top + (i / columns) * row
                photoPanel(c, RectF(x, t, x + tile, t + tile), photos.getOrNull(i), w.brand)
                val b = text(c, w.brand.uppercase(), x, t + tile + 14, tile, brandPaint(22f), 1)
                text(c, w.model, x, b + 2, tile, bodyPaint(27f, Color.WHITE), 1)
            }
            signature(c, height - M / 2 - 10)
        }
    }

    internal suspend fun drawVersus(a: SharedWatch, b: SharedWatch, pa: Bitmap?, pb: Bitmap?): Bitmap = draw(W, 1080) { c ->
        val gap = 36f
        val tile = (W - 2 * M - gap) / 2
        text(c, "Which one?", M, M, W - 2 * M, titlePaint(70f), 1)
        listOf(a to pa, b to pb).forEachIndexed { i, (w, photo) ->
            val x = M + i * (tile + gap)
            val t = 190f
            photoPanel(c, RectF(x, t, x + tile, t + tile + 60), photo, w.brand)
            // The letter to answer with.
            val badge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD }
            c.drawCircle(x + 52, t + 52, 36f, badge)
            val letter = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = DEEP; textSize = 42f; typeface = BOLD; textAlign = Paint.Align.CENTER }
            c.drawText(if (i == 0) "A" else "B", x + 52, t + 67, letter)
            var y = t + tile + 60 + 24
            y = text(c, w.brand.uppercase(), x, y, tile, brandPaint(28f), 1) + 4
            y = text(c, w.model, x, y, tile, titlePaint(38f), 2) + 10
            if (w.facts.isNotBlank()) text(c, w.facts, x, y, tile, bodyPaint(27f), 1)
        }
        signature(c, 1080 - M / 2 - 10)
    }

    private suspend fun draw(width: Int, height: Int, content: (Canvas) -> Unit): Bitmap = withContext(Dispatchers.Default) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val back = Paint().apply { shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), TEAL, DEEP, Shader.TileMode.CLAMP) }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), back)
        content(canvas)
        bitmap
    }

    private fun photoPanel(c: Canvas, r: RectF, photo: Bitmap?, brand: String) {
        val shape = Path().apply { addRoundRect(r, 44f, 44f, Path.Direction.CW) }
        c.save()
        c.clipPath(shape)
        c.drawRect(r, Paint().apply { color = Color.WHITE })
        if (photo != null && photo.width > 0 && photo.height > 0) {
            // The whole watch, not cropped, with a little air around it.
            val inset = r.width() * 0.03f
            val scale = min((r.width() - 2 * inset) / photo.width, (r.height() - 2 * inset) / photo.height)
            val w = photo.width * scale
            val h = photo.height * scale
            val to = RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2)
            c.drawBitmap(photo, Rect(0, 0, photo.width, photo.height), to, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        } else {
            c.drawRect(r, Paint().apply { color = MIST })
            val initial = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = TEAL; textSize = r.width() * 0.4f; typeface = SERIF; textAlign = Paint.Align.CENTER }
            c.drawText(brand.take(1).uppercase(), r.centerX(), r.centerY() + initial.textSize * 0.35f, initial)
        }
        c.restore()
    }

    private fun qr(c: Canvas, r: RectF, text: String) {
        if (!QrCodes.fits(text)) return
        val shape = Path().apply { addRoundRect(r, 24f, 24f, Path.Direction.CW) }
        c.save()
        c.clipPath(shape)
        c.drawRect(r, Paint().apply { color = Color.WHITE })
        // Drawn at its own size, not stretched: blurred edges make a code harder to read.
        val code = QrCodes.bitmap(text, r.width().toInt())
        c.drawBitmap(code, r.centerX() - code.width / 2f, r.centerY() - code.height / 2f, null)
        c.restore()
    }

    private fun signature(c: Canvas, bottom: Float) {
        c.drawText("Watch-Watcher", M, bottom, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD; textSize = 30f; typeface = MEDIUM; letterSpacing = 0.04f })
    }

    /** Draws wrapped text from [y] down and returns where it ends. */
    private fun text(c: Canvas, text: String, x: Float, y: Float, width: Float, paint: TextPaint, lines: Int): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
        c.save()
        c.translate(x, y)
        layout.draw(c)
        c.restore()
        return y + layout.height
    }

    private fun brandPaint(size: Float) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD; textSize = size; typeface = MEDIUM; letterSpacing = 0.08f }
    private fun titlePaint(size: Float) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = size; typeface = SERIF }
    private fun bodyPaint(size: Float, tint: Int = PALE) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = tint; textSize = size; typeface = Typeface.SANS_SERIF }

    private companion object {
        const val W = 1080
        const val M = 60f
        const val QR = 250f
        const val PHOTO_PX = 1200
        const val TILE_PX = 600
        const val GRID_MAX = 12
        const val KEEP_MS = 60 * 60 * 1000L
        /** Offline, a photo that isn't saved on the phone never comes: the card is then drawn without it. */
        const val PHOTO_WAIT_MS = 6_000L
        val TEAL = Color.rgb(0x0B, 0x4F, 0x4A)
        val DEEP = Color.rgb(0x06, 0x24, 0x2B)
        val GOLD = Color.rgb(0xE6, 0xC2, 0x7A)
        val PALE = Color.rgb(0xD5, 0xE6, 0xE3)
        val SOFT = Color.rgb(0x9F, 0xBD, 0xB9)
        val MIST = Color.rgb(0xDF, 0xEC, 0xE9)
        val SERIF: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val BOLD: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
}
