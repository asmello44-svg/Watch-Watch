package com.watchwatcher.app.data.collection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.accuracy.AccuracyMath
import com.watchwatcher.app.data.accuracy.Verdict
import com.watchwatcher.app.data.backup.BackupSnapshots
import com.watchwatcher.app.data.db.AccuracyReadingEntity
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.DocumentKind
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.db.WatchDocumentEntity
import com.watchwatcher.app.data.report.InsuranceReport
import com.watchwatcher.app.data.report.PageSink
import com.watchwatcher.app.data.report.ReportData
import com.watchwatcher.app.data.report.ReportText
import com.watchwatcher.app.data.report.ReportWatch
import com.watchwatcher.app.data.settings.SettingsRepository
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Accuracy checks, receipts and warranty cards, warranty reminders and the insurance report. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CollectionCareTest {

    private lateinit var context: Context
    private lateinit var db: WatchDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var documents: WatchDocuments
    private val zone = ZoneId.of("America/New_York")
    private val day = 86_400_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context)
        // Its own folder: the test app clears stray photos from the app's folder when it starts.
        documents = WatchDocuments(context, db.collectionDao(), File(context.cacheDir, "test-documents"))
        documents.dir.deleteRecursively()
    }

    @After
    fun tearDown() = db.close()

    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun reading(at: Long, offsetSeconds: Double, startsRun: Boolean = false, id: Long = 0) =
        AccuracyReadingEntity(id = id, itemId = 1, takenAt = at, offsetMs = (offsetSeconds * 1000).toLong(), startsRun = startsRun)

    // ---- JSON export ---------------------------------------------------------------------------

    @Test
    fun `a JSON export keeps how a watch was bought, its papers and certificates`() = runBlocking {
        val repo = CollectionRepository(db.collectionDao(), db.priceDao())
        db.collectionDao().insert(
            CollectionItemEntity(
                brand = "Tudor", model = "Black Bay 58", reference = "M79030N-0001", serialNumber = "X1234",
                purchasedFrom = "Henne Jewelers", purchaseChannel = "Authorized dealer", papersDate = at("2025-11-06T12:00:00"),
                certifications = listOf("COSC", "Certified pre-owned"), extras = listOf("Spare strap", "Hang tags"),
                hasBox = true, hasPapers = true,
            ),
        )
        val json = repo.exportJson()
        db.collectionDao().getAll().forEach { db.collectionDao().delete(it) }
        assertEquals(1, repo.importJson(json))
        val back = db.collectionDao().getAll().single()
        assertEquals("Authorized dealer", back.purchaseChannel)
        assertEquals(at("2025-11-06T12:00:00"), back.papersDate)
        assertEquals(listOf("COSC", "Certified pre-owned"), back.certifications)
        assertEquals(listOf("Spare strap", "Hang tags"), back.extras)
        assertEquals("X1234", back.serialNumber)
    }

    @Test
    fun `an export from before provenance was recorded still imports`() = runBlocking {
        val repo = CollectionRepository(db.collectionDao(), db.priceDao())
        val old = """{"version":1,"items":[{"id":7,"brand":"Omega","model":"Speedmaster","status":"OWNED"}],"wears":[]}"""
        assertEquals(1, repo.importJson(old))
        val back = db.collectionDao().getAll().single()
        assertNull(back.purchaseChannel)
        assertTrue(back.certifications.isEmpty())
    }

    @Test
    fun `marking a Wanted watch as owned moves it instead of adding a second copy`() = runBlocking {
        val repo = CollectionRepository(db.collectionDao(), db.priceDao())
        val bb58 = CatalogWatchEntity(id = "tudor-bb58", brand = "Tudor", model = "Black Bay 58", reference = "M7939G1A0NRU-0001")
        val wantedId = repo.addFromCatalog(bb58, OwnershipStatus.WISHLIST)
        assertEquals(wantedId, repo.addFromCatalog(bb58, OwnershipStatus.WISHLIST))

        val ownedId = repo.addFromCatalog(bb58, OwnershipStatus.OWNED)
        assertEquals(wantedId, ownedId)
        val items = db.collectionDao().getAll()
        assertEquals(1, items.size)
        assertEquals(OwnershipStatus.OWNED, items.single().status)

        // Owning one doesn't stop the user from adding the same model to Wanted again.
        assertTrue(repo.addFromCatalog(bb58, OwnershipStatus.WISHLIST) != ownedId)
        assertEquals(2, db.collectionDao().getAll().size)
    }

    // ---- Accuracy ----------------------------------------------------------------------------

    @Test
    fun `the offset is the shown minute against network time, across 12-hour faces and midnight`() {
        // Seconds hand at 12 when network time was 14:59:47.6: a watch showing 3:00 is 12.4 s ahead.
        assertEquals(12_400L, AccuracyMath.offsetMs(at("2026-12-10T14:59:47.600"), 3, 0, zone))
        assertEquals(12_400L, AccuracyMath.offsetMs(at("2026-12-10T14:59:47.600"), 15, 0, zone))
        // Showing 2:59 at 14:59:47.6 means it is 47.6 s behind.
        assertEquals(-47_600L, AccuracyMath.offsetMs(at("2026-12-10T14:59:47.600"), 2, 59, zone))
        // Just after midnight, a watch still showing 11:59 from the day before is 65 s behind.
        assertEquals(-65_000L, AccuracyMath.offsetMs(at("2026-12-11T00:00:05"), 23, 59, zone))
        assertEquals(-65_000L, AccuracyMath.offsetMs(at("2026-12-11T00:00:05"), 11, 59, zone))
        // Just before midnight, one already showing 12:00 is ahead.
        assertEquals(3_000L, AccuracyMath.offsetMs(at("2026-12-10T23:59:57"), 0, 0, zone))
    }

    @Test
    fun `the rate is the drift per day over the current run`() {
        val start = at("2026-12-01T08:00")
        val readings = listOf(
            reading(start - 5 * day, 40.0, startsRun = true, id = 1), // an older run that ended when the watch was set
            reading(start, 1.0, startsRun = true, id = 2),
            reading(start + day, 4.1, id = 3),
            reading(start + 2 * day, 6.9, id = 4),
            reading(start + 3 * day, 10.0, id = 5),
        )
        val summary = AccuracyMath.summarize(readings, "Automatic")
        assertEquals(listOf(5L, 4L, 3L, 2L), summary.run.map { it.id })
        assertEquals(3.0, summary.rate!!.secondsPerDay, 0.05)
        assertEquals(Verdict.EXCELLENT, summary.rate!!.verdict)
        assertEquals(10.0, summary.currentOffsetSeconds!!, 0.0)
        assertEquals("+3 s/day", AccuracyMath.formatRate(summary.rate!!.secondsPerDay))

        // Two checks an hour apart are too close for a rate.
        val tooSoon = AccuracyMath.summarize(listOf(reading(start, 0.0, true), reading(start + 3_600_000, 1.0)), "Automatic")
        assertNull(tooSoon.rate)
        assertTrue(tooSoon.needsMoreTime)
    }

    @Test
    fun `quartz and mechanical watches are judged by different standards`() {
        assertEquals(Verdict.CHECK, AccuracyMath.verdict(2.0, "Quartz"))
        assertEquals(Verdict.EXCELLENT, AccuracyMath.verdict(0.3, "Solar quartz"))
        assertEquals(Verdict.EXCELLENT, AccuracyMath.verdict(2.0, "Automatic"))
        assertEquals(Verdict.NORMAL, AccuracyMath.verdict(-12.0, "Manual winding"))
        assertEquals(Verdict.CHECK, AccuracyMath.verdict(25.0, null))
        assertEquals("−1 min 5 s", AccuracyMath.formatOffset(-65.0))
        assertEquals("+12.4 s", AccuracyMath.formatOffset(12.4))
        // Worded after rounding to a tenth.
        assertEquals("+59.9 s", AccuracyMath.formatOffset(59.94))
        assertEquals("+1 min", AccuracyMath.formatOffset(59.96))
        assertEquals("+0 s", AccuracyMath.formatOffset(-0.04))
    }

    @Test
    fun `accuracy checks are stored, survive a backup, and go when the watch is deleted`() = runBlocking {
        val repo = CollectionRepository(db.collectionDao(), db.priceDao())
        val id = repo.save(CollectionItemEntity(brand = "Tudor", model = "Black Bay 58", status = OwnershipStatus.OWNED))
        repo.addReading(AccuracyReadingEntity(itemId = id, takenAt = 1_000, offsetMs = 500, startsRun = true))
        repo.addReading(AccuracyReadingEntity(itemId = id, takenAt = 1_000 + day, offsetMs = 3_500))

        val snapshots = BackupSnapshots(db, settings)
        val snapshot = BackupSnapshots.decode(BackupSnapshots.encode(snapshots.export()))
        assertEquals(2, snapshot.readings.size)
        db.collectionDao().deleteAll()
        assertTrue(repo.readingsFor(id).first().isEmpty())

        snapshots.restore(snapshot)
        assertEquals(listOf(3_500L, 500L), repo.readingsFor(id).first().map { it.offsetMs })
    }

    // ---- Warranty ----------------------------------------------------------------------------

    @Test
    fun `a warranty ending within a month is flagged, including on its last day`() = runBlocking {
        val now = System.currentTimeMillis()
        val today = CollectionRepository.today()
        val items = listOf(
            CollectionItemEntity(id = 1, brand = "Omega", model = "Speedmaster", warrantyUntil = now + 20 * day),
            CollectionItemEntity(id = 2, brand = "Tudor", model = "Pelagos", warrantyUntil = now + 400 * day),
            CollectionItemEntity(id = 3, brand = "Seiko", model = "SKX007", warrantyUntil = now - day),
            CollectionItemEntity(id = 4, brand = "Rolex", model = "Explorer", status = OwnershipStatus.WISHLIST, warrantyUntil = now + day),
            // Ends today, as the date picker stores it: still covered today.
            CollectionItemEntity(id = 5, brand = "Cartier", model = "Santos", warrantyUntil = today * day),
        )
        val stats = CollectionRepository.computeStats(items, emptyList(), today)
        assertEquals(listOf(1L, 5L), stats.warrantyEnding.map { it.id })

        val key = "1:${now + 20 * day}"
        assertEquals(setOf(key), settings.newWarrantyNotices(setOf(key)))
        // Notifications were off, so nothing was shown: it's tried again next time.
        settings.recordWarrantyNotices(current = setOf(key), announced = emptySet())
        assertEquals(setOf(key), settings.newWarrantyNotices(setOf(key)))
        settings.recordWarrantyNotices(current = setOf(key), announced = setOf(key))
        assertEquals(emptySet<String>(), settings.newWarrantyNotices(setOf(key)))
        // A new warranty date gets its own reminder.
        assertEquals(setOf("1:123"), settings.newWarrantyNotices(setOf("1:123")))
    }

    @Test
    fun `a picked date means that day, west of UTC too`() {
        val picked = LocalDate.of(2027, 3, 15).toEpochDay() * day // what the date picker gives for March 15
        assertEquals(LocalDate.of(2027, 3, 15), CalendarDates.dayOf(picked, zone))
        assertEquals(LocalDate.of(2027, 3, 15), CalendarDates.dayOf(picked, ZoneId.of("Asia/Tokyo")))
        assertEquals("Mar 15, 2027", CalendarDates.format(picked, zone = zone))
        // The purchase date filled in when a watch is added is a moment, read in local time:
        // 9 pm in New York is already the next day in UTC.
        val evening = at("2027-03-14T21:00")
        assertEquals(LocalDate.of(2027, 3, 14), CalendarDates.dayOf(evening, zone))
        assertEquals(picked - day, CalendarDates.forPicker(evening, zone))
        // A warranty covers its last day and has ended the day after.
        assertEquals(0L, CalendarDates.daysFrom(LocalDate.of(2027, 3, 15), picked, zone))
        assertEquals(-1L, CalendarDates.daysFrom(LocalDate.of(2027, 3, 16), picked, zone))
    }

    // ---- Receipts and warranty cards ----------------------------------------------------------

    private fun photo(name: String, color: Int = Color.WHITE): Uri {
        val file = File(context.cacheDir, name)
        Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            .compress(Bitmap.CompressFormat.PNG, 100, file.outputStream())
        return Uri.fromFile(file)
    }

    @Test
    fun `receipt photos are copied into the app and removed with their watch`() = runBlocking {
        val repo = CollectionRepository(db.collectionDao(), db.priceDao())
        val id = repo.save(CollectionItemEntity(brand = "Tudor", model = "Black Bay 58"))
        val docId = documents.add(id, DocumentKind.RECEIPT, photo("receipt.png"))!!
        val doc = documents.observe(id).first().single()
        assertEquals(docId, doc.id)
        assertTrue(documents.file(doc).exists())
        assertEquals(300, documents.bitmap(doc, 1000)!!.width)

        // Deleting the watch drops the record; the leftover file is cleaned up.
        repo.delete(repo.get(id)!!)
        documents.removeOrphans()
        assertFalse(documents.file(doc).exists())
    }

    @Test
    fun `restoring a backup keeps receipt photos with the same watch only`() = runBlocking {
        val repo = CollectionRepository(db.collectionDao(), db.priceDao())
        val tudor = repo.save(CollectionItemEntity(brand = "Tudor", model = "Black Bay 58"))
        val omega = repo.save(CollectionItemEntity(brand = "Omega", model = "Speedmaster"))
        documents.add(tudor, DocumentKind.WARRANTY, photo("card.png"))
        documents.add(omega, DocumentKind.RECEIPT, photo("omega.png"))
        val snapshots = BackupSnapshots(db, settings)
        // The backup has the Tudor under the same id, but a different watch where the Omega was.
        val snapshot = snapshots.export().let { s ->
            s.copy(items = s.items.map { if (it.id == omega) it.copy(brand = "Seiko", model = "SKX007") else it })
        }

        snapshots.restore(snapshot)

        assertEquals(listOf(DocumentKind.WARRANTY), db.collectionDao().getAllDocuments().map { it.kind })
        assertEquals(tudor, db.collectionDao().getAllDocuments().single().itemId)
    }

    // ---- Insurance report --------------------------------------------------------------------

    @Test
    fun `the report lists what an insurer needs and leaves out what isn't known`() {
        val w = ReportWatch(
            item = CollectionItemEntity(
                id = 1, brand = "Tudor", model = "Black Bay 58", reference = "M7939A1A0NU-0001", serialNumber = "X12345",
                purchaseDate = at("2025-03-01T12:00"), purchasePrice = 5350.0, purchasedFrom = "Louis Anthony Jewelers",
                purchaseChannel = "Authorized dealer", hasBox = true, hasPapers = true, papersDate = at("2025-03-01T12:00"),
                certifications = listOf("Chronometer certificate (COSC)"), extras = listOf("Hang tags", "Extra links"),
                estimatedValue = 5525.0,
            ),
            catalog = null,
            documents = listOf(
                WatchDocumentEntity(itemId = 1, kind = DocumentKind.RECEIPT, fileName = "a.jpg"),
                WatchDocumentEntity(itemId = 1, kind = DocumentKind.WARRANTY, fileName = "b.jpg"),
            ),
        )
        val rows = ReportText.rows(w, "USD").toMap()
        assertEquals("X12345", rows["Serial number"])
        assertTrue(rows["Purchased"]!!.contains("$5,350") && rows["Purchased"]!!.endsWith("from Louis Anthony Jewelers"))
        assertEquals("Box and Papers", rows["Box & papers"])
        assertEquals("Authorized dealer", rows["Bought through"])
        assertTrue(rows["Papers dated"]!!.contains("2025"))
        assertEquals("Chronometer certificate (COSC)", rows["Certification"])
        assertEquals("Hang tags, Extra links", rows["Also included"])
        assertEquals("Receipt, Warranty card", rows["Papers on file"])
        assertFalse("Last service" in rows)
        val data = ReportData(listOf(w), "USD", at("2026-12-10T12:00"))
        assertEquals("1 watch · Paid $5,350 · Estimated value $5,525", ReportText.summary(data))
        assertEquals("watch-collection-2026-12-10.pdf", ReportText.fileName(at("2026-12-10T12:00")))
    }

    @Test
    fun `picking a known shop fills in how the watch was bought`() {
        assertEquals("Authorized dealer", Provenance.channelFor("Henne Jewelers"))
        assertEquals("Pre-owned dealer", Provenance.channelFor("Bob's Watches"))
        assertNull(Provenance.channelFor("A friend"))
        assertEquals("Full set (box and papers)", Provenance.setLabel(hasBox = true, hasPapers = true))
        assertEquals("Watch only", Provenance.setLabel(hasBox = false, hasPapers = false))
    }

    @Test
    fun `the report has the owned watches, then a page for each receipt`() = runBlocking {
        val repo = CollectionRepository(db.collectionDao(), db.priceDao())
        val id = repo.save(CollectionItemEntity(brand = "Tudor", model = "Black Bay 58", serialNumber = "X12345", purchasePrice = 5350.0))
        repo.save(CollectionItemEntity(brand = "Rolex", model = "Explorer", status = OwnershipStatus.WISHLIST))
        documents.add(id, DocumentKind.RECEIPT, photo("r.png", Color.rgb(200, 30, 30)))
        val report = InsuranceReport(context, db.collectionDao(), db.catalogDao(), documents)

        val data = report.data("USD")
        assertEquals("only watches you own are listed", listOf("Black Bay 58"), data.watches.map { it.item.model })
        val pages = mutableListOf<Bitmap>()
        val sink = object : PageSink {
            override fun startPage(width: Int, height: Int, number: Int) =
                Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }.also { pages += it })
            override fun finishPage() = Unit
        }

        assertEquals(2, report.render(data, sink))
        assertEquals(2, pages.size)
        // The cover and watch page has text on it; the second page shows the (red) receipt.
        assertTrue(pages[0].countNonWhite() > 1000)
        val middle = pages[1].getPixel(pages[1].width / 2, pages[1].height / 2)
        assertTrue(Color.red(middle) > 150 && Color.green(middle) < 100)
    }

    @Test
    fun `a watch with long notes carries on over the next pages, clear of the footer`() = runBlocking {
        val notes = (1..400).joinToString("\n") { "Service note $it: regulated, new gaskets, pressure tested." }
        val w = ReportWatch(CollectionItemEntity(id = 1, brand = "Omega", model = "Speedmaster", notes = notes), catalog = null, documents = emptyList())
        val report = InsuranceReport(context, db.collectionDao(), db.catalogDao(), documents)
        val pages = mutableListOf<Bitmap>()
        val sink = object : PageSink {
            override fun startPage(width: Int, height: Int, number: Int) =
                Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }.also { pages += it })
            override fun finishPage() = Unit
        }
        val count = report.render(ReportData(listOf(w), "USD", at("2026-12-10T12:00")), sink)
        assertTrue("400 lines of notes need several pages, got $count", count >= 4)
        pages.forEach { page ->
            // The band between the last line of text and the footer stays empty on every page.
            val margin = 40
            val band = IntArray(page.width * 14).also { page.getPixels(it, 0, page.width, 0, page.height - margin - 15, page.width, 14) }
            assertTrue("text ran into the footer", band.all { it == Color.WHITE })
        }
        // And the last note made it in.
        assertTrue(pages.last().countNonWhite() > 500)
    }

    @Test
    fun `receipt photos are scaled to fit, whatever the decoder`() {
        val big = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888)
        assertEquals(1, WatchDocuments.sampleSize(4000, 3000, 2400))
        val fitted = WatchDocuments.fitWithin(big, 2400)
        assertEquals(2400, fitted.width)
        assertEquals(1800, fitted.height)
        val small = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        assertTrue(WatchDocuments.fitWithin(small, 2400) === small)
    }

    private fun Bitmap.countNonWhite(): Int {
        val px = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        return px.count { it != Color.WHITE }
    }
}
