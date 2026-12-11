package com.watchwatcher.app.ui

import android.graphics.Bitmap
import java.nio.ByteBuffer

/**
 * Robolectric's native graphics look up Java's NIO buffer classes once, from whichever thread first
 * hands a buffer to native code. When that's a background image-decoding thread, the lookup can
 * fail and abort the test JVM ("Class not found: java/nio/FloatBuffer"). Doing it first from the
 * test thread avoids that. The full suite got this for free from earlier tests; run alone, these
 * tests didn't.
 */
internal object NativeGraphicsWarmUp {
    fun ensure() {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { copyPixelsToBuffer(ByteBuffer.allocate(4)) }.recycle()
    }
}
