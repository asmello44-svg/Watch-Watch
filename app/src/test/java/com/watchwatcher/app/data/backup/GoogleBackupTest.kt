package com.watchwatcher.app.data.backup

import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.PricePointEntity
import com.watchwatcher.app.data.db.PriceTrackerEntity
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.db.WearEntity
import com.watchwatcher.app.data.net.Http
import com.watchwatcher.app.data.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.Proxy

/**
 * Google backup against a stand-in for Google Drive: what gets saved, when it's restored, and that a backup is
 * never overwritten by accident.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class GoogleBackupTest {

    private lateinit var db: WatchDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var server: MockWebServer
    private val drive = FakeDrive()
    private val auth = FakeAuth()
    private var clock = 1_000_000L
    private lateinit var backup: GoogleBackup

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context)
        resetSettings()
        server = MockWebServer().apply { dispatcher = drive; start() }
        // Every request goes to the local server; the host it was meant for travels in a header.
        val http = Http(
            OkHttpClient.Builder().proxy(Proxy.NO_PROXY).addInterceptor { chain ->
                val original = chain.request().url
                val local = original.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(local).header("X-Original-Host", original.host).build())
            }.build(),
        )
        backup = GoogleBackup(BackupSnapshots(db, settings), DriveBackupStore(http), auth, settings, now = { clock })
    }

    @After
    fun tearDown() = runBlocking {
        db.close()
        server.shutdown()
        resetSettings() // settings outlive the test
    }

    private suspend fun resetSettings() {
        settings.signOutGoogle()
        settings.setCurrency("USD")
        settings.setSerpApiKey("")
    }

    private suspend fun seed(): Long {
        val dao = db.collectionDao()
        db.catalogDao().upsert(CatalogWatchEntity(id = "user-mine", brand = "Smiths", model = "Everest", reference = "PRS-25", source = CatalogWatchEntity.SOURCE_USER))
        val owned = dao.insert(
            CollectionItemEntity(catalogId = "user-mine", brand = "Smiths", model = "Everest", reference = "PRS-25", purchasePrice = 1_000.0, imageUri = "content://media/picker/0/42", serviceIntervalYears = null,
                purchaseChannel = "Private sale", papersDate = 1_600_000_000_000, certifications = listOf("Certificate of authenticity"), extras = listOf("Spare strap"),
            ),
        )
        val wanted = dao.insert(
            CollectionItemEntity(brand = "Tudor", model = "Black Bay 58", reference = "M79030N-0001", status = OwnershipStatus.WISHLIST, imageUri = "https://example.com/bb58.jpg"),
        )
        dao.insertWear(WearEntity(itemId = owned, day = 20_000))
        dao.insertWear(WearEntity(itemId = owned, day = 20_001))
        val tracker = db.priceDao().insertTracker(
            PriceTrackerEntity(collectionItemId = wanted, brand = "Tudor", model = "Black Bay 58", reference = "M79030N-0001", query = "Tudor M79030N", targetPrice = 3_500.0, trackedUrls = listOf("https://www.hennejewelers.com/products/bb58")),
        )
        db.priceDao().insertPricePoint(PricePointEntity(trackerId = tracker, timestamp = 5, bestPrice = 3_900.0, medianPrice = 4_000.0, offerCount = 3))
        db.newsDao().insertAll(
            listOf(
                NewsArticleEntity(id = "saved", title = "A story worth keeping", url = "https://example.com/a", sourceName = "Fratello", feedId = "fratello", publishedAt = 1, isBookmarked = true),
                NewsArticleEntity(id = "other", title = "Just news", url = "https://example.com/b", sourceName = "Fratello", feedId = "fratello", publishedAt = 2),
            ),
        )
        settings.setCurrency("EUR")
        settings.setPreferredDealer("Bob's Watches")
        settings.setSerpApiKey("secret-serp-key")
        return wanted
    }

    @Test
    fun `Google's catch-all sign-in error says where to look`() {
        val message = PlayServicesDriveAuth.messageFor(8)!!
        assertTrue(message.contains("isn't registered with Google yet") && message.contains("README"))
        assertTrue(PlayServicesDriveAuth.messageFor(10)!!.contains("registered with Google first"))
        assertEquals(null, PlayServicesDriveAuth.messageFor(16)) // the user closed the Google screen
    }

    @Test
    fun `a backup brings back watches, wear days, price tracking, saved stories and settings`() = runBlocking {
        val wanted = seed()
        val snapshots = BackupSnapshots(db, settings)
        val text = BackupSnapshots.encode(snapshots.export())
        assertFalse("API keys must never leave the device", text.contains("secret-serp-key"))

        // Restore onto a "new phone": an empty database and different settings.
        db.close()
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WatchDatabase::class.java).allowMainThreadQueries().build()
        settings.setCurrency("USD")
        settings.setPreferredDealer("Henne Jewelers")
        BackupSnapshots(db, settings).restore(BackupSnapshots.decode(text))

        val items = db.collectionDao().getAll().associateBy { it.id }
        assertEquals(2, items.size)
        val owned = items.values.single { it.status == OwnershipStatus.OWNED }
        assertEquals(1_000.0, owned.purchasePrice)
        assertEquals("Private sale", owned.purchaseChannel)
        assertEquals(1_600_000_000_000, owned.papersDate)
        assertEquals(listOf("Certificate of authenticity"), owned.certifications)
        assertEquals(listOf("Spare strap"), owned.extras)
        assertNull("a cleared service interval stays cleared", owned.serviceIntervalYears)
        assertNull("gallery links only work on the phone that picked them", owned.imageUri)
        assertEquals("https://example.com/bb58.jpg", items[wanted]!!.imageUri)
        assertEquals(listOf(20_000L, 20_001L), db.collectionDao().getAllWears().filter { it.itemId == owned.id }.map { it.day }.sorted())

        val tracker = db.priceDao().allTrackers().single()
        assertEquals("the tracker still belongs to the Wanted watch", wanted, tracker.collectionItemId)
        assertEquals(3_500.0, tracker.targetPrice)
        assertEquals(listOf("https://www.hennejewelers.com/products/bb58"), tracker.trackedUrls)
        assertEquals(3_900.0, db.priceDao().allHistory().single { it.trackerId == tracker.id }.bestPrice, 0.0)
        assertEquals(listOf("saved"), db.newsDao().bookmarked().map { it.id })
        assertEquals("Smiths", db.catalogDao().get("user-mine")?.brand)
        assertEquals("EUR", settings.current().currency)
        assertEquals("Bob's Watches", settings.current().preferredDealer)
        assertEquals("secret-serp-key", settings.current().serpApiKey) // this device's key is left alone
    }

    @Test
    fun `first sign-in with no backup yet backs this device up to the app's Drive folder`() = runBlocking {
        seed()
        val result = backup.connect("token-1")

        assertTrue(result is Connected.BackedUp)
        assertEquals(1, (result as Connected.BackedUp).counts.owned)
        assertEquals(listOf("create"), drive.writes)
        assertTrue("saved in the hidden app folder", drive.createdMetadata!!.contains("\"parents\":[\"appDataFolder\"]"))
        assertEquals("Black Bay 58", BackupSnapshots.decode(drive.content!!).items.single { it.status == OwnershipStatus.WISHLIST }.model)
        val s = settings.current()
        assertEquals("owner@example.com", s.googleEmail)
        assertEquals("Alex Collector", s.googleName)
        assertEquals(clock, s.lastBackupAt)
        assertEquals("", s.backupError)
    }

    @Test
    fun `signing in on a new phone restores the backup without asking`() = runBlocking {
        seed()
        drive.store(BackupSnapshots.encode(BackupSnapshots(db, settings).export()))
        db.close()
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WatchDatabase::class.java).allowMainThreadQueries().build()
        backup = rebuild()

        val result = backup.connect("token-1")

        assertTrue(result is Connected.Restored)
        assertEquals(2, db.collectionDao().getAll().size)
        assertTrue("nothing was uploaded over the backup", drive.writes.isEmpty())
        assertEquals(BackupOutcome.Unchanged, backup.backUp())
    }

    @Test
    fun `when the backup and this device both have watches, the user chooses and nothing is overwritten meanwhile`() = runBlocking {
        drive.store(BackupSnapshots.encode(BackupSnapshot(items = listOf(CollectionItemEntity(id = 7, brand = "Omega", model = "Speedmaster", reference = "310.30.42.50.01.001")))))
        seed()

        val result = backup.connect("token-1")
        assertTrue(result is Connected.Choose)
        result as Connected.Choose
        assertEquals(1, result.backup.owned)
        assertEquals(1, result.device.owned)
        assertTrue(settings.current().backupConflict)

        assertEquals("automatic backups wait for the choice", BackupOutcome.Conflict, backup.backUp())
        assertTrue(drive.writes.isEmpty())

        backup.keepDevice()
        assertEquals(listOf("update"), drive.writes)
        assertFalse(settings.current().backupConflict)
        assertEquals(2, BackupSnapshots.decode(drive.content!!).items.size)
    }

    @Test
    fun `choosing the backup replaces this device's watches`() = runBlocking {
        drive.store(BackupSnapshots.encode(BackupSnapshot(items = listOf(CollectionItemEntity(id = 7, brand = "Omega", model = "Speedmaster", reference = "310.30.42.50.01.001")))))
        seed()
        backup.connect("token-1")

        backup.keepBackup()

        assertEquals(listOf("Speedmaster"), db.collectionDao().getAll().map { it.model })
        assertTrue(db.priceDao().allTrackers().isEmpty())
        assertFalse(settings.current().backupConflict)
        assertTrue(drive.writes.isEmpty())
    }

    @Test
    fun `only changes are uploaded, and a backup changed on another device is never overwritten`() = runBlocking {
        seed()
        backup.connect("token-1")
        drive.writes.clear()

        assertEquals("nothing changed", BackupOutcome.Unchanged, backup.backUp())
        db.collectionDao().insert(CollectionItemEntity(brand = "Seiko", model = "Alpinist", reference = "SPB121"))
        clock += 60_000
        assertEquals(BackupOutcome.Uploaded, backup.backUp())
        assertEquals(listOf("update"), drive.writes)

        drive.store(drive.content!!, modified = "2026-12-11T09:00:00.000Z") // the Googlebook backed up since
        db.collectionDao().insert(CollectionItemEntity(brand = "Casio", model = "G-Shock", reference = "DW-5600E"))
        assertEquals(BackupOutcome.Conflict, backup.backUp())
        assertEquals(listOf("update"), drive.writes)
        assertTrue(settings.current().backupConflict)
    }

    @Test
    fun `an expired token is swapped for a fresh one once`() = runBlocking {
        seed()
        backup.connect("token-1")
        drive.validTokens = setOf("token-2") // token-1 has expired
        db.collectionDao().insert(CollectionItemEntity(brand = "Seiko", model = "Alpinist", reference = "SPB121"))

        assertEquals(BackupOutcome.Uploaded, backup.backUp())
        assertEquals(listOf("token-1"), auth.invalidated)
    }

    @Test
    fun `Google problems are explained in plain words`() = runBlocking {
        seed()
        backup.connect("token-1")
        db.collectionDao().insert(CollectionItemEntity(brand = "Seiko", model = "Alpinist", reference = "SPB121"))

        drive.failure = MockResponse().setResponseCode(403)
            .setBody("""{"error":{"code":403,"message":"Google Drive API has not been used in project 1 before or it is disabled.","errors":[{"reason":"accessNotConfigured"}]}}""")
        val off = backup.backUp() as BackupOutcome.Failed
        assertTrue(off.message, off.message.contains("Google Drive API isn't turned on"))
        assertFalse("retrying won't help until it's turned on", off.retryable)
        assertEquals(off.message, settings.current().backupError)

        drive.failure = null
        auth.signedIn = false
        val signedOut = backup.backUp() as BackupOutcome.Failed
        assertEquals("Sign in with Google again to keep backing up.", signedOut.message)

        auth.signedIn = true
        assertEquals(BackupOutcome.Uploaded, backup.backUp())
        assertEquals("a working backup clears the message", "", settings.current().backupError)
    }

    @Test
    fun `signing in again after access lapsed carries on backing up instead of asking`() = runBlocking {
        seed()
        backup.connect("token-1")
        db.collectionDao().insert(CollectionItemEntity(brand = "Seiko", model = "Alpinist", reference = "SPB121"))
        auth.signedIn = false
        assertTrue(backup.backUp() is BackupOutcome.Failed)
        assertEquals(GoogleBackup.SIGN_IN_AGAIN, settings.current().backupError)

        auth.signedIn = true
        val result = backup.connect("token-1")

        assertTrue("$result", result is Connected.BackedUp)
        assertFalse(settings.current().backupConflict)
        assertEquals("", settings.current().backupError)
        assertEquals(3, BackupSnapshots.decode(drive.content!!).items.size)
    }

    @Test
    fun `signing out keeps the backup in Google Drive`() = runBlocking {
        seed()
        backup.connect("token-1")
        backup.signOut()

        assertTrue(auth.signedOutOf == "owner@example.com")
        assertEquals("", settings.current().googleEmail)
        assertEquals(0L, settings.current().lastBackupAt)
        assertTrue(drive.content != null)
        assertEquals(BackupOutcome.NotSignedIn, backup.backUp())
    }

    private fun rebuild(): GoogleBackup {
        val http = Http(
            OkHttpClient.Builder().proxy(Proxy.NO_PROXY).addInterceptor { chain ->
                val original = chain.request().url
                val local = original.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(local).header("X-Original-Host", original.host).build())
            }.build(),
        )
        return GoogleBackup(BackupSnapshots(db, settings), DriveBackupStore(http), auth, settings, now = { clock })
    }

    private class FakeAuth : GoogleDriveAuth {
        var token = "token-1"
        var signedIn = true
        val invalidated = mutableListOf<String>()
        var signedOutOf: String? = null
        override suspend fun begin(email: String?) = SignInStep.Granted(token)
        override fun finish(data: Intent?) = token
        override suspend fun silentToken(email: String) = token.takeIf { signedIn }
        override suspend fun invalidate(token: String) {
            invalidated += token
            this.token = "token-2"
        }
        override suspend fun signOut(email: String) {
            signedOutOf = email
        }
    }

    /** Just enough of the Drive API: one file in the app folder, bearer tokens, and its error format. */
    private class FakeDrive : Dispatcher() {
        var content: String? = null
        var modified = ""
        var createdMetadata: String? = null
        val writes = mutableListOf<String>()
        var validTokens = setOf("token-1", "token-2")
        var failure: MockResponse? = null
        private var version = 0

        fun store(text: String, modified: String = nextModified()) {
            content = text
            this.modified = modified
        }

        private fun nextModified() = "2026-12-10T10:00:%02d.000Z".format(++version)

        private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

        private fun file() = """{"id":"backup-1","modifiedTime":"$modified","size":"${content?.length ?: 0}"}"""

        override fun dispatch(request: RecordedRequest): MockResponse {
            val token = request.getHeader("Authorization")?.removePrefix("Bearer ")
            if (token !in validTokens) {
                return MockResponse().setResponseCode(401).setBody("""{"error":{"code":401,"message":"Invalid Credentials","errors":[{"reason":"authError"}]}}""")
            }
            failure?.let { return it }
            val url = request.requestUrl!!
            val path = url.encodedPath
            val body = request.body.readUtf8()
            return when {
                path == "/drive/v3/about" -> json("""{"user":{"displayName":"Alex Collector","emailAddress":"owner@example.com"}}""")
                path == "/drive/v3/files" -> json(if (content == null) """{"files":[]}""" else """{"files":[${file()}]}""")
                path == "/drive/v3/files/backup-1" && url.queryParameter("alt") == "media" -> json(content!!)
                path == "/upload/drive/v3/files" && request.method == "POST" -> {
                    val boundary = request.getHeader("Content-Type")!!.substringAfter("boundary=")
                    val parts = body.split("--$boundary").drop(1).dropLast(1).map { it.substringAfter("\r\n\r\n").removeSuffix("\r\n") }
                    createdMetadata = parts[0]
                    store(parts[1])
                    writes += "create"
                    json(file())
                }
                path == "/upload/drive/v3/files/backup-1" && request.method == "PATCH" -> {
                    store(body)
                    writes += "update"
                    json(file())
                }
                else -> MockResponse().setResponseCode(404).setBody("{}")
            }
        }
    }
}
