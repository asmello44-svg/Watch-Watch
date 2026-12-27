package com.watchwatcher.app.data.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.watchwatcher.app.data.backup.BackupSnapshots
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.db.WatchDatabase
import com.watchwatcher.app.data.settings.SettingsRepository
import com.watchwatcher.app.data.specs.ManufacturerSpecsService
import com.watchwatcher.app.ui.NativeGraphicsWarmUp
import java.util.Base64
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class ShareTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: WatchDatabase
    private lateinit var friends: FriendRepository

    private val page = "https://www.omegawatches.com/en-us/watch-omega-speedmaster-31030425001001"
    private val speedy = CatalogWatchEntity(
        id = "omega-speedmaster-310-30-42-50-01-001", brand = "Omega", model = "Speedmaster Moonwatch", reference = "310.30.42.50.01.001",
        caseDiameterMm = 42.0, waterResistanceM = 50, movementType = "Manual", manufacturerUrl = page, searchText = "omega speedmaster",
    )

    @Before
    fun setUp() = runBlocking {
        NativeGraphicsWarmUp.ensure()
        db = Room.inMemoryDatabaseBuilder(context, WatchDatabase::class.java).allowMainThreadQueries().build()
        db.catalogDao().upsertAll(listOf(speedy))
        friends = FriendRepository(db.friendDao(), db.collectionDao(), db.catalogDao(), SettingsRepository(context))
    }

    @After fun tearDown() = db.close()

    private fun scan(picture: Bitmap): String {
        val pixels = IntArray(picture.width * picture.height)
        picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(picture.width, picture.height, pixels)))).text
    }

    private fun alex(id: String = "alex1", at: Long = 1_000, owned: List<ListedWatch> = listOf(ListedWatch("Omega", "Speedmaster Moonwatch", "310.30.42.50.01.001", speedy.id))) =
        FriendList(id, "Alex", at, owned, listOf(ListedWatch("Tudor", "Black Bay 58", "M79030N-0001")))

    @Test
    fun `a watch's QR code opens its page on any phone and the watch in the app`() = runBlocking {
        val w = SharedWatch.of(null, speedy)!!
        assertEquals("42 mm · Manual · 50 m", w.facts)
        val text = scan(QrCodes.bitmap(WatchLinks.forQr(w), 480))
        assertTrue(text, text.startsWith(page))
        assertEquals(SharedThing.Watch(speedy.id), friends.recognize(text, ManufacturerSpecsService::firstUrlIn))
        // The page itself, shared from a browser, finds the watch too; an unknown page is imported.
        assertEquals(SharedThing.Watch(speedy.id), friends.recognize("Look! $page?utm_source=x", ManufacturerSpecsService::firstUrlIn))
        assertEquals(SharedThing.Page("https://www.tudorwatch.com/en/watches/ranger"), friends.recognize("https://www.tudorwatch.com/en/watches/ranger", ManufacturerSpecsService::firstUrlIn))
        assertEquals(SharedThing.Unknown, friends.recognize("WIFI:S:home;P:secret;;", ManufacturerSpecsService::firstUrlIn))
    }

    @Test
    fun `a watch without a page still has a QR code`() = runBlocking {
        val item = CollectionItemEntity(brand = "Vintage & Co", model = "Diver #7", reference = "", status = OwnershipStatus.OWNED)
        val text = scan(QrCodes.bitmap(WatchLinks.forQr(SharedWatch.of(item, null)!!), 480))
        assertTrue(text, text.startsWith("https://www.google.com/search?q="))
        assertTrue(friends.recognize(text, ManufacturerSpecsService::firstUrlIn) is SharedThing.Web)
    }

    @Test
    fun `a shared list says nothing about money, serial numbers or notes`() {
        val item = CollectionItemEntity(
            brand = "Omega", model = "Speedmaster Moonwatch", reference = "310.30.42.50.01.001", status = OwnershipStatus.OWNED,
            purchasePrice = 6_543.0, estimatedValue = 7_654.0, serialNumber = "SER-998877", notes = "from grandpa", purchasedFrom = "Henne Jewelers",
        )
        val list = FriendList.of(listOf(item), "me1", "Alex", owned = true, wanted = true, now = 5)
        val everything = ShareText.list(list) + FriendCode.decode(ShareText.list(list)) + SharedWatch.of(item, null) + WatchLinks.forQr(SharedWatch.of(item, null)!!)
        for (secret in listOf("6543", "7654", "998877", "grandpa", "Henne")) assertFalse(secret, everything.contains(secret))
    }

    @Test
    fun `a list survives being sent in a message`() = runBlocking {
        val message = "hey, here you go:\n" + ShareText.list(alex()) + "\n\nsent from my phone"
        assertTrue(message.contains("• Omega Speedmaster Moonwatch"))
        assertEquals(alex(), FriendCode.decode(message))
        assertEquals(SharedThing.List, friends.recognize(message, ManufacturerSpecsService::firstUrlIn))
        assertEquals(alex(), friends.offered.first())
        assertTrue("nothing is added before the user agrees", friends.friends.first().isEmpty())
    }

    @Test
    fun `a list with a dozen watches fits a QR code a camera can read`() {
        val many = List(24) { ListedWatch("Grand Seiko", "Heritage Collection No. $it", "SBGA${200 + it * 7}") }
        val code = FriendCode.encode(alex(owned = many))
        assertTrue("${code.length}", QrCodes.fits(code))
        assertEquals(many, FriendCode.decode(scan(QrCodes.bitmap(code, 720)))!!.owned)
    }

    @Test
    fun `broken and hostile codes are refused or cleaned`() {
        assertNull(FriendCode.decode("WW1:AAAAAAAAAAAA"))
        assertNull(FriendCode.decode("WW1:" + "A".repeat(100_000)))
        val whole = FriendCode.encode(alex())
        assertNull("a cut-off code", FriendCode.decode(whole.dropLast(20)))
        // A small code that unpacks to something enormous.
        val bomb = java.util.zip.Deflater(9, true).run {
            setInput(ByteArray(20_000_000)); finish()
            val out = ByteArray(40_000); val n = deflate(out); out.copyOf(n)
        }
        assertNull(FriendCode.decode("WW1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(bomb)))
        val odd = FriendCode.decode(FriendCode.encode(FriendList("a/b'1", "\u202EAl\u0000ex" + "x".repeat(99), 1, List(900) { ListedWatch("B$it", "M\n$it", "", "../../etc") }, listOf(ListedWatch("", "nothing")))))!!
        assertEquals("ab1", odd.shareId)
        assertEquals("Alex" + "x".repeat(36), odd.name)
        assertEquals(400, odd.owned.size)
        assertEquals(ListedWatch("B0", "M0"), odd.owned.first())
        assertTrue(odd.wanted.isEmpty())
        assertNull("an empty list", FriendCode.decode(FriendCode.encode(FriendList("a", "b", 1))))
    }

    @Test
    fun `a newer list replaces a friend's old one, and your own is recognised`() = runBlocking {
        val id = friends.add(alex())!!
        assertEquals(id, friends.add(alex(at = 2_000, owned = emptyList())))
        val now = friends.friends.first().single()
        assertEquals(2_000, now.list.sharedAt)
        assertTrue(now.list.owned.isEmpty())
        val mine = friends.myList()
        assertEquals("the same id every time", mine.shareId, friends.myList().shareId)
        assertNull(friends.add(mine.copy(owned = alex().owned)))
        friends.remove(id)
        assertTrue(friends.friends.first().isEmpty())
    }

    @Test
    fun `what two collectors have in common`() {
        val bb58 = ListedWatch("TUDOR", "Black Bay Fifty-Eight", "M79030N0001")
        val pelagos = ListedWatch("Tudor", "Pelagos 39")
        val mine = FriendList("me", "Me", 1, owned = listOf(bb58), wanted = listOf(alex().owned.single(), pelagos))
        val common = InCommon.of(mine, alex().copy(wanted = alex().wanted + pelagos))
        assertTrue(common.bothOwn.isEmpty())
        assertEquals(setOf(bb58.matchKey), common.theyWantYouOwn)
        assertEquals(setOf(alex().owned.single().matchKey), common.youWantTheyOwn)
        assertEquals(setOf(pelagos.matchKey), common.bothWant)
    }

    @Test
    fun `friends come back with a backup without replacing newer lists`() = runBlocking {
        val settings = SettingsRepository(context)
        friends.add(alex())
        friends.add(alex(id = "sam1").copy(name = "Sam"))
        val backup = BackupSnapshots.decode(BackupSnapshots.encode(BackupSnapshots(db, settings).export()))
        friends.friends.first().forEach { friends.remove(it.id) }
        friends.add(alex(at = 9_000))
        BackupSnapshots(db, settings).restore(backup)
        assertEquals(mapOf("Alex" to 9_000L, "Sam" to 1_000L), friends.friends.first().associate { it.list.name to it.list.sharedAt })
    }

    @Test
    fun `share pictures are drawn with a code that scans`() = runBlocking {
        val cards = ShareCards(context)
        val photo = Bitmap.createBitmap(400, 500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(40, 60, 90)) }
        val w = SharedWatch.of(null, speedy)!!
        val card = cards.drawWatch(w, photo)
        assertEquals(1080 to 1350, card.width to card.height)
        val corner = Bitmap.createBitmap(card, 1080 - 60 - 250, 1350 - 60 - 250, 250, 250)
        assertEquals(WatchLinks.forQr(w), scan(Bitmap.createScaledBitmap(corner, 500, 500, false)))
        assertEquals("the photo is on the card", Color.rgb(40, 60, 90), card.getPixel(540, 445))

        val grid = cards.drawList("Alex’s watches", "3 owned", List(3) { w }, List(3) { photo }, more = 0)
        assertEquals(1080, grid.width)
        assertEquals(1080 to 1080, cards.drawVersus(w, w.copy(photo = null), photo, null).let { it.width to it.height })
        val saved = cards.watch(w.copy(photo = null))
        assertNotNull(context.contentResolver.openInputStream(saved.uri)!!.use { it.readBytes() })
        assertEquals("com.watchwatcher.app", saved.uri.authority!!.removeSuffix(".files").removeSuffix(".debug"))
    }

    @Test
    fun `a note for Google Keep has the watch and its link, and nothing private`() {
        val mine = CollectionItemEntity(
            id = 7, catalogId = speedy.id, brand = "Omega", model = "Speedmaster Moonwatch", reference = speedy.reference, status = OwnershipStatus.OWNED,
            serialNumber = "SN-12345", purchasePrice = 6789.0, notes = "gift from Sam",
        )
        val watch = SharedWatch.of(mine, speedy)!!
        val picture = android.net.Uri.parse("content://com.watchwatcher.app.files/shares/a.png")
        val intent = KeepNote.watch(watch, "My Omega Speedmaster Moonwatch", picture).intent()
        assertEquals("com.google.android.keep", intent.`package`)
        assertEquals(android.content.Intent.ACTION_SEND, intent.action)
        assertEquals("Omega Speedmaster Moonwatch", intent.getStringExtra(android.content.Intent.EXTRA_SUBJECT))
        val text = intent.getStringExtra(android.content.Intent.EXTRA_TEXT)!!
        assertTrue(text, "Reference 310.30.42.50.01.001" in text && page in text && "42 mm" in text)
        listOf("SN-12345", "6789", "gift").forEach { assertFalse(it, it in text) }
        assertTrue("Keep may read the picture", intent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals("without a picture it's a plain note", "text/plain", KeepNote.watch(watch, "x", null).intent().type)
    }

    @Test
    fun `a list in Google Keep has one watch to a line, ready for checkboxes`() {
        val wanted = listOf(ListedWatch("Tudor", "Black Bay 58", "M79030N-0001"), ListedWatch("Rolex", "Submariner 124060", "124060"), ListedWatch("Brew", "Metric"))
        val note = KeepNote.list(FriendList("id", "Alex", 0, wanted = wanted))
        assertEquals("Watches I want", note.title)
        assertEquals(listOf("Tudor Black Bay 58 (M79030N-0001)", "Rolex Submariner 124060", "Brew Metric"), note.text.lines())
        val both = KeepNote.list(FriendList("id", "Alex", 0, owned = wanted.take(1), wanted = wanted.drop(1)))
        assertEquals("My watches", both.title)
        assertEquals("Owned\nTudor Black Bay 58 (M79030N-0001)\n\nWanted\nRolex Submariner 124060\nBrew Metric", both.text)
    }
}
