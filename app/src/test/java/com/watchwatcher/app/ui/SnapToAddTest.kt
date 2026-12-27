package com.watchwatcher.app.ui

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.content.IntentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import com.watchwatcher.app.MainActivity
import com.watchwatcher.app.WatchWatcherApp
import com.watchwatcher.app.data.collection.CalendarDates
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.DocumentKind
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.snap.PhotoTextProblem
import com.watchwatcher.app.data.snap.PhotoTextReader
import com.watchwatcher.app.data.snap.TextLine
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** From the camera to a saved watch: the photo's text fills in the form, and the photo is kept with the watch. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class SnapToAddTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WatchWatcherApp>()
    private lateinit var before: PhotoTextReader

    @Before
    fun setUp(): Unit = runBlocking {
        NativeGraphicsWarmUp.ensure()
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-port-xhdpi")
        SharedFiles.forgetFolders()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(app).build())
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        app.container.catalog.ensureSeeded()
        app.container.settings.setOnboardingDone()
        before = app.container.photoText
    }

    @After
    fun tearDown() {
        app.container.photoText = before
        SingletonImageLoader.reset()
    }

    /** The camera app takes a picture whose text is [card]. */
    private fun ActivityScenario<MainActivity>.photograph(vararg card: String) {
        app.container.photoText = PhotoTextReader { _, _ -> card.mapIndexed { i, row -> TextLine(row, 0, i * 40, 400, i * 40 + 30) } }
        onActivity { activity ->
            val shot = shadowOf(activity).nextStartedActivityForResult
            assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, shot.intent.action)
            val target = IntentCompat.getParcelableExtra(shot.intent, MediaStore.EXTRA_OUTPUT, Uri::class.java)!!
            activity.contentResolver.openOutputStream(target)!!.use { Bitmap.createBitmap(64, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
            shadowOf(activity).receiveResult(shot.intent, Activity.RESULT_OK, null)
        }
        compose.waitForIdle()
    }

    private fun ComposeTestRule.waitForText(text: String) {
        waitUntil(15_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun ComposeTestRule.tap(text: String) {
        waitForText(text)
        val node = onAllNodes(hasText(text)).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        waitForIdle()
    }

    @Test
    fun `a photo of a warranty card fills in the watch and is kept as its document`(): Unit = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText("My collection")
            compose.onAllNodes(hasContentDescription("Add a watch")).onFirst().performClick()
            compose.tap("Snap its card or receipt")
            compose.waitForText("Fill in from a photo") // the camera has opened over it
            scenario.photograph("ROLEX", "INTERNATIONAL GUARANTEE", "M126610LN-0001", "7K2J81X4", "HENNE JEWELERS", "14 MAR 2024")
            compose.waitForText("Filled in from your photo")
            compose.waitForText("The watch, reference, serial number, date, dealer. Check before you save.")
            compose.waitForText("Submariner Date")
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/phone-38-snap-to-add.png")
            compose.tap("Save")
            compose.waitUntil(15_000) { runBlocking { app.container.database.collectionDao().getAll().isNotEmpty() } }
            val saved = app.container.database.collectionDao().getAll().single()
            assertEquals("rolex-submariner-date-126610ln", saved.catalogId)
            assertEquals("7K2J81X4", saved.serialNumber)
            assertEquals("Henne Jewelers", saved.purchasedFrom)
            assertEquals("Authorized dealer", saved.purchaseChannel)
            assertEquals(CalendarDates.millisOf(LocalDate.of(2024, 3, 14)), saved.purchaseDate)
            assertTrue(saved.hasPapers)
            compose.waitUntil(15_000) { runBlocking { app.container.documents.all().isNotEmpty() } }
            assertTrue("the camera's copy is gone", app.container.snaps.listFiles().isNullOrEmpty())
            assertEquals(DocumentKind.WARRANTY, app.container.documents.all().single().kind)
        }
    }

    @Test
    fun `when the card fits several watches the user says which`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText("My collection")
            compose.onAllNodes(hasContentDescription("Add a watch")).onFirst().performClick()
            compose.tap("Snap its card or receipt")
            scenario.photograph("PATEK PHILIPPE", "Certificate of Origin", "Ref. 5167A", "Case No. 6123456")
            compose.waitForText("Which one is it?")
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/phone-39-snap-which-one.png")
            compose.tap("5167A-001 · Black dial")
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Which one is it?").fetchSemanticsNodes().isEmpty() }
            compose.waitForText("Aquanaut")
        }
    }

    @Test
    fun `an existing watch gets its missing details and keeps what was typed`(): Unit = runBlocking {
        val id = app.container.database.collectionDao().insert(
            CollectionItemEntity(brand = "Omega", model = "My Speedy", reference = "", serialNumber = "MINE-1", status = OwnershipStatus.OWNED),
        )
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.tap("My Speedy")
            compose.onAllNodes(hasContentDescription("Edit")).onFirst().performClick()
            compose.tap("  Take photo")
            scenario.photograph("OMEGA", "INTERNATIONAL WARRANTY", "Reference 310.30.42.50.01.001", "Serial No. 88123456")
            compose.waitForText("Filled in from your photo")
            compose.tap("Save")
            compose.waitUntil(15_000) { runBlocking { app.container.collection.get(id)!!.reference.isNotEmpty() } }
            val saved = app.container.collection.get(id)!!
            assertEquals("My Speedy", saved.model)
            assertEquals("310.30.42.50.01.001", saved.reference)
            assertEquals("MINE-1", saved.serialNumber)
        }
    }

    @Test
    fun `a photo that can't be read says why and the form still works`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText("My collection")
            compose.onAllNodes(hasContentDescription("Add a watch")).onFirst().performClick()
            compose.tap("Snap its card or receipt")
            app.container.photoText = PhotoTextReader { _, _ -> throw PhotoTextProblem("Couldn't read that photo") }
            scenario.onActivity { a -> shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, Activity.RESULT_OK, null) }
            compose.waitForText("Couldn't read that photo")
            compose.onAllNodes(hasText("Brand*")).onFirst().performTextInput("Tudor")
            compose.waitForText("Tudor")
        }
    }
}
