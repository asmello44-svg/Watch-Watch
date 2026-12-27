package com.watchwatcher.app.data.share

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

object QrCodes {
    /** The longest text that still makes a code phones read easily off a screen. */
    const val MAX_CHARS = 1_100

    fun fits(text: String): Boolean = text.length <= MAX_CHARS

    /** Black on white with the white border scanners need, at least [size] pixels wide. */
    fun bitmap(text: String, size: Int): Bitmap {
        val matrix = QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, size, size,
            mapOf(
                EncodeHintType.ERROR_CORRECTION to if (text.length > 400) ErrorCorrectionLevel.L else ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 3,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            ),
        )
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h) { i -> if (matrix.get(i % w, i / w)) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }
}
