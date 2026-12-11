package com.watchwatcher.app.data.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import coil3.SingletonImageLoader
import com.watchwatcher.app.Features
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.watchwatcher.app.data.collection.CalendarDates
import com.watchwatcher.app.data.collection.WatchDocuments
import com.watchwatcher.app.data.db.CatalogDao
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionDao
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.WatchDocumentEntity
import com.watchwatcher.app.data.price.Money
import java.io.File
import java.io.OutputStream
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One owned watch as it appears in the report. */
data class ReportWatch(
    val item: CollectionItemEntity,
    val catalog: CatalogWatchEntity?,
    val documents: List<WatchDocumentEntity>,
)

data class ReportData(val watches: List<ReportWatch>, val currency: String, val generatedAt: Long) {
    val totalPaid: Double get() = watches.sumOf { it.item.purchasePrice ?: 0.0 }
    val totalValue: Double get() = watches.sumOf { it.item.estimatedValue ?: it.item.purchasePrice ?: 0.0 }
    val documentCount: Int get() = watches.sumOf { it.documents.size }
}

/** The words in the report, kept apart from the drawing so they can be checked in tests. */
object ReportText {
    const val TITLE = "Watch collection record"

    fun fileName(generatedAt: Long): String =
        "watch-collection-" + Instant.ofEpochMilli(generatedAt).atZone(ZoneId.systemDefault()).toLocalDate() + ".pdf"

    fun date(millis: Long): String = DateFormat.getDateInstance(DateFormat.LONG).format(Date(millis))

    /** A purchase, service or warranty date: a day, not a moment (see [CalendarDates]). */
    fun day(millis: Long): String = CalendarDates.format(millis, FormatStyle.LONG)

    fun summary(data: ReportData): String = buildList {
        add(if (data.watches.size == 1) "1 watch" else "${data.watches.size} watches")
        if (data.totalPaid > 0) add("Paid ${Money.format(data.totalPaid, data.currency)}")
        if (data.totalValue > 0) add("Estimated value ${Money.format(data.totalValue, data.currency)}")
    }.joinToString(" · ")

    const val DISCLAIMER = "Estimated values come from recent prices at reputable dealers, or what was paid where none is known. " +
        "They are not appraisals. Purchase details, serial numbers and photos were entered by the owner."

    fun title(w: ReportWatch): String = listOf(w.item.brand, w.item.model).filter { it.isNotBlank() }.joinToString(" ") +
        (w.item.nickname?.takeIf { it.isNotBlank() }?.let { " “$it”" } ?: "")

    /** Label and value rows for one watch; rows without a value are left out. */
    fun rows(w: ReportWatch, currency: String): List<Pair<String, String>> {
        val i = w.item
        val c = w.catalog
        return listOf(
            "Reference" to i.reference.ifBlank { c?.reference.orEmpty() },
            "Serial number" to i.serialNumber.orEmpty(),
            "Purchased" to listOfNotNull(
                i.purchaseDate?.let(::day),
                i.purchasePrice?.let { Money.format(it, currency) },
                i.purchasedFrom?.takeIf { it.isNotBlank() }?.let { "from $it" },
            ).joinToString(" · "),
            "Bought through" to i.purchaseChannel.orEmpty(),
            "Estimated value" to (i.estimatedValue?.let { v ->
                Money.format(v, currency) + (i.estimatedValueUpdatedAt?.let { " (as of ${date(it)})" } ?: "")
            } ?: ""),
            "Condition" to i.condition.orEmpty(),
            "Box & papers" to listOfNotNull("Box".takeIf { i.hasBox }, "Papers".takeIf { i.hasPapers }).joinToString(" and ").ifEmpty { "Neither" },
            "Papers dated" to (i.papersDate?.let(::day) ?: ""),
            "Certification" to i.certifications.joinToString(", "),
            "Also included" to i.extras.joinToString(", "),
            "Case" to listOfNotNull(
                c?.caseDiameterMm?.let { if (it % 1.0 == 0.0) "${it.toInt()} mm" else "$it mm" },
                c?.caseMaterial,
            ).joinToString(", "),
            "Movement" to listOfNotNull(c?.movement, c?.movementType).distinct().joinToString(", "),
            "Last service" to (i.lastServiceDate?.let(::day) ?: ""),
            "Warranty until" to (i.warrantyUntil?.let(::day) ?: ""),
            "Papers on file" to w.documents.groupingBy { it.kind.label }.eachCount()
                .map { (label, n) -> if (n == 1) label else "$label ×$n" }.joinToString(", "),
            "Notes" to i.notes.orEmpty().trim(),
        ).filter { it.second.isNotBlank() }
    }

    fun documentCaption(w: ReportWatch, doc: WatchDocumentEntity): String =
        doc.kind.label + " · " + title(w) + (w.item.serialNumber?.takeIf { it.isNotBlank() }?.let { " · Serial $it" } ?: "")
}

/** Builds the insurance report PDF: a summary, a page block per watch, then each receipt and warranty photo. */
class InsuranceReport(
    private val context: Context,
    private val collectionDao: CollectionDao,
    private val catalogDao: CatalogDao,
    private val documents: WatchDocuments,
) {
    suspend fun data(currency: String, now: Long = System.currentTimeMillis()): ReportData {
        val docs = collectionDao.getAllDocuments().groupBy { it.itemId }
        val watches = collectionDao.getAll()
            .filter { it.status == OwnershipStatus.OWNED }
            .sortedWith(compareBy({ it.brand.lowercase() }, { it.model.lowercase() }))
            .map { item -> ReportWatch(item, item.catalogId?.let { catalogDao.get(it) }, docs[item.id].orEmpty()) }
        return ReportData(watches, currency, now)
    }

    /** Writes the report into the app's cache and returns a link other apps can be given to read it. */
    suspend fun writeForSharing(data: ReportData): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, ReportText.fileName(data.generatedAt))
        file.outputStream().use { write(data, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    suspend fun writeTo(uri: Uri, data: ReportData) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { write(data, it) } ?: error("Couldn't open the file")
    }

    suspend fun write(data: ReportData, out: OutputStream) {
        val pdf = PdfDocument()
        try {
            render(data, PdfSink(pdf))
            withContext(Dispatchers.IO) { pdf.writeTo(out) }
        } finally {
            pdf.close()
        }
    }

    /** Draws every page of the report into [sink] and returns how many pages there are. */
    internal suspend fun render(data: ReportData, sink: PageSink): Int =
        PdfWriter(sink, pageSize(), data.generatedAt).run {
            cover(data)
            // One photo in memory at a time, so a large collection doesn't run out of memory.
            data.watches.forEach { w ->
                val photo = loadPicture(w)
                try {
                    watch(w, data.currency, photo)
                } finally {
                    photo?.recycle()
                }
            }
            data.watches.forEach { w ->
                w.documents.forEach { doc -> documentPage(ReportText.documentCaption(w, doc), documents.bitmap(doc, DOC_PX)) }
            }
            finish()
            pages
        }

    private suspend fun loadPicture(w: ReportWatch): Bitmap? {
        val source = Features.shownPhoto(w.item.imageUri) ?: Features.shownPhoto(w.catalog?.imageUrl) ?: return null
        val request = ImageRequest.Builder(context).data(source).size(PHOTO_PX).allowHardware(false).build()
        val result = runCatching { SingletonImageLoader.get(context).execute(request) }.getOrNull()
        return (result as? SuccessResult)?.image?.toBitmap()?.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** US Letter in the US and Canada, A4 elsewhere (points). */
    private fun pageSize(): Pair<Int, Int> =
        if (Locale.getDefault().country in setOf("US", "CA")) 612 to 792 else 595 to 842

    companion object {
        private const val PHOTO_PX = 480
        private const val DOC_PX = 1600
    }
}

/** Where report pages are drawn: a PDF on the phone, plain pictures in tests. */
internal interface PageSink {
    fun startPage(width: Int, height: Int, number: Int): Canvas
    fun finishPage()
}

private class PdfSink(private val pdf: PdfDocument) : PageSink {
    private var page: PdfDocument.Page? = null

    override fun startPage(width: Int, height: Int, number: Int): Canvas =
        pdf.startPage(PdfDocument.PageInfo.Builder(width, height, number).create()).also { page = it }.canvas

    override fun finishPage() {
        page?.let(pdf::finishPage)
        page = null
    }
}

/** Lays out pages top to bottom, starting a new page when a block doesn't fit. */
private class PdfWriter(private val sink: PageSink, size: Pair<Int, Int>, private val generatedAt: Long) {
    private val width = size.first
    private val height = size.second
    private val margin = 40f
    private val contentWidth = width - 2 * margin
    private var pageNumber = 0
    private var page: Canvas? = null
    private var y = 0f

    val pages: Int get() = pageNumber

    private val titlePaint = text(22f, bold = true)
    private val headingPaint = text(13.5f, bold = true)
    private val bodyPaint = text(10f)
    private val labelPaint = text(9f, color = 0xFF5F6368.toInt())
    private val smallPaint = text(8f, color = 0xFF80868B.toInt())
    private val rulePaint = Paint().apply { color = 0xFFDADCE0.toInt(); strokeWidth = 0.75f }
    private val platePaint = Paint().apply { color = 0xFFF1F3F4.toInt() }

    private val canvas: Canvas get() = page ?: newPage()

    /** Where text stops on a page, above the footer. */
    private val bottom = height - margin - 16

    fun cover(data: ReportData) {
        newPage()
        drawText(ReportText.TITLE, titlePaint)
        y += 4
        drawText("Prepared ${ReportText.date(generatedAt)}", bodyPaint)
        y += 8
        drawText(ReportText.summary(data), headingPaint)
        if (data.documentCount > 0) {
            drawText("Photos of ${data.documentCount} receipts, warranty cards and certificates follow the watches.", bodyPaint)
        }
        y += 6
        drawText(ReportText.DISCLAIMER, smallPaint)
        y += 10
        rule()
        if (data.watches.isEmpty()) drawText("No watches are marked as owned yet.", bodyPaint)
    }

    fun watch(w: ReportWatch, currency: String, photo: Bitmap?) {
        val photoSize = 104f
        val textX = margin + photoSize + 16
        val textWidth = (width - margin - textX).toInt()
        val title = layout(ReportText.title(w), headingPaint, textWidth)
        val rows = ReportText.rows(w, currency).map { (label, value) ->
            layout(label.uppercase(), labelPaint, textWidth) to layout(value, bodyPaint, textWidth)
        }
        val textHeight = title.height + 6 + rows.sumOf { (l, v) -> l.height + v.height + 5 }
        val blockHeight = maxOf(photoSize, textHeight.toFloat()) + 18
        // A watch is kept on one page when it fits on one. When it doesn't (long notes), the photo,
        // title and first row stay together and the rest carries on over the next pages.
        val head = title.height + 6 + (rows.firstOrNull()?.let { (l, v) -> l.height + v.getLineBottom(0) + 5 } ?: 0)
        ensureRoom(if (blockHeight <= bottom - margin) blockHeight else maxOf(photoSize, head.toFloat()) + 18)

        val top = y
        val firstPage = pageNumber
        canvas.drawRoundRect(RectF(margin, top, margin + photoSize, top + photoSize), 8f, 8f, platePaint)
        if (photo != null) canvas.drawBitmap(photo, null, fit(photo, RectF(margin + 4, top + 4, margin + photoSize - 4, top + photoSize - 4)), null)

        var ty = drawLayout(title, textX, top) + 6
        rows.forEach { (label, value) ->
            // A label never sits alone at the bottom of a page.
            if (ty + label.height + value.getLineBottom(0) > bottom) {
                newPage()
                ty = y
            }
            ty = drawLayout(label, textX, ty)
            ty = flow(value, textX, ty) + 5
        }
        y = (if (pageNumber == firstPage) maxOf(top + photoSize, ty) else ty) + 8
        rule()
    }

    /** Draws [l] from [top], carrying lines that don't fit over to new pages. Returns where it ends. */
    private fun flow(l: StaticLayout, x: Float, top: Float): Float {
        var at = top
        var line = 0
        while (line < l.lineCount) {
            var end = line
            while (end < l.lineCount && at + l.getLineBottom(end) - l.getLineTop(line) <= bottom) end++
            if (end == line) {
                if (at > margin) {
                    newPage()
                    at = y
                    continue
                }
                end = line + 1 // A single line taller than a page: draw it anyway.
            }
            val from = l.getLineTop(line).toFloat()
            val to = l.getLineBottom(end - 1).toFloat()
            canvas.withTranslation(x, at - from) {
                withClip(0f, from, l.width.toFloat(), to) { l.draw(this) }
            }
            at += to - from
            line = end
            if (line < l.lineCount) {
                newPage()
                at = y
            }
        }
        return at
    }

    fun documentPage(caption: String, bitmap: Bitmap?) {
        newPage()
        drawText(caption, headingPaint)
        y += 6
        if (bitmap == null) {
            drawText("This photo is no longer on the device.", bodyPaint)
            return
        }
        val area = RectF(margin, y, width - margin, bottom)
        canvas.drawBitmap(bitmap, null, fit(bitmap, area), null)
        bitmap.recycle()
    }

    fun finish() {
        page?.let { footer(it); sink.finishPage() }
        page = null
    }

    private fun newPage(): Canvas {
        finish()
        pageNumber++
        val p = sink.startPage(width, height, pageNumber)
        page = p
        y = margin
        return p
    }

    private fun ensureRoom(needed: Float) {
        if (page == null || y + needed > bottom) newPage()
    }

    private fun footer(c: Canvas) {
        c.drawText("Watch-Watcher · ${ReportText.TITLE} · ${ReportText.date(generatedAt)}", margin, height - margin + 14, smallPaint)
        val n = "Page $pageNumber"
        c.drawText(n, width - margin - smallPaint.measureText(n), height - margin + 14, smallPaint)
    }

    private fun drawText(text: String, paint: TextPaint) {
        val l = layout(text, paint, contentWidth.toInt())
        ensureRoom(l.height.toFloat())
        y = drawLayout(l, margin, y)
    }

    private fun rule() {
        ensureRoom(10f)
        canvas.drawLine(margin, y, width - margin, y, rulePaint)
        y += 10
    }

    private fun drawLayout(l: StaticLayout, x: Float, top: Float): Float {
        canvas.withTranslation(x, top) { l.draw(this) }
        return top + l.height
    }

    private fun layout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(1.5f, 1f)
            .build()

    private fun text(size: Float, bold: Boolean = false, color: Int = Color.BLACK) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun fit(b: Bitmap, area: RectF): RectF {
        val scale = minOf(area.width() / b.width, area.height() / b.height)
        val w = b.width * scale
        val h = b.height * scale
        val left = area.left + (area.width() - w) / 2
        val top = area.top + (area.height() - h) / 2
        return RectF(left, top, left + w, top + h)
    }
}
