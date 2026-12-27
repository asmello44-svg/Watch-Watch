package com.watchwatcher.app.data.snap

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.watchwatcher.app.ui.NativeGraphicsWarmUp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Very large photos are read at a size that fits in the phone's memory. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class PhotoSizeTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() { NativeGraphicsWarmUp.ensure() }

    private fun photo(w: Int, h: Int) = File(context.cacheDir, "photo-$w.jpg").also { f ->
        f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565).compress(Bitmap.CompressFormat.JPEG, 60, it) }
    }.toUri()

    @Test
    fun `a huge photo is made smaller, a normal one is left alone`() {
        readable(context, photo(6000, 4000)).let { assertEquals(READABLE_PX to 2000, it.width to it.height) }
        readable(context, photo(1200, 900)).let { assertEquals(1200 to 900, it.width to it.height) }
    }
}
