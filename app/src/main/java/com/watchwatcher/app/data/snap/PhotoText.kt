package com.watchwatcher.app.data.snap

import androidx.annotation.RequiresApi
import android.os.Build
import android.graphics.ImageDecoder
import android.graphics.Bitmap
import android.content.Context
import android.net.Uri
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** A line of text found in a photo, and where it is. */
data class TextLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Why a photo couldn't be read, in words for the user. */
class PhotoTextProblem(message: String) : Exception(message)

/** Reads the text in a photo. */
fun interface PhotoTextReader {
    /** The photo's lines of text; throws [PhotoTextProblem] when it can't be read. */
    suspend fun read(context: Context, photo: Uri): List<TextLine>
}

/** Google's text recognition, part of Play services. It works on the phone itself: the photo isn't sent anywhere. */
class PlayServicesTextReader : PhotoTextReader {
    override suspend fun read(context: Context, photo: Uri): List<TextLine> {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) {
            throw PhotoTextProblem("Reading photos needs Google Play services, which this device doesn't have")
        }
        val image = withContext(Dispatchers.IO) { runCatching { open(context, photo) }.getOrNull() } ?: throw PhotoTextProblem("Couldn't open that photo")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            return suspendCancellableCoroutine { waiting ->
                recognizer.process(image)
                    .addOnSuccessListener { text ->
                        waiting.resume(
                            text.textBlocks.flatMap { it.lines }.mapNotNull { line -> line.boundingBox?.let { TextLine(line.text, it.left, it.top, it.right, it.bottom) } },
                        )
                    }
                    .addOnFailureListener { e ->
                        val gettingReady = (e as? MlKitException)?.errorCode == MlKitException.UNAVAILABLE
                        waiting.resumeWithException(PhotoTextProblem(if (gettingReady) "Google is still setting up text reading. Try again in a minute." else "Couldn't read that photo"))
                    }
            }
        } finally {
            recognizer.close()
        }
    }
}

/**
 * The photo, upright, and no larger than reading needs: a 50-megapixel photo at full size takes 200 MB of
 * memory, which can close the app, and takes longer to read without being read any better.
 */
private fun open(context: Context, photo: Uri): InputImage =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) InputImage.fromBitmap(readable(context, photo), 0) else InputImage.fromFilePath(context, photo)

@RequiresApi(Build.VERSION_CODES.P)
internal fun readable(context: Context, photo: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, photo)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > READABLE_PX) decoder.setTargetSize(
            (info.size.width.toLong() * READABLE_PX / longest).toInt().coerceAtLeast(1),
            (info.size.height.toLong() * READABLE_PX / longest).toInt().coerceAtLeast(1),
        )
    }

internal const val READABLE_PX = 3_000

/**
 * The lines as rows, top to bottom: a card's label and the value beside it are found as separate lines,
 * so whatever sits side by side is joined, left to right.
 */
fun rows(lines: List<TextLine>): List<String> {
    val rows = mutableListOf<MutableList<TextLine>>()
    for (line in lines.filter { it.text.isNotBlank() }.sortedBy { it.top + it.bottom }) {
        val middle = (line.top + line.bottom) / 2
        val row = rows.lastOrNull()?.takeIf { r ->
            val first = r.first()
            middle in first.top..first.bottom && r.none { it.left < line.right && line.left < it.right }
        }
        if (row != null) row += line else rows += mutableListOf(line)
    }
    return rows.map { r -> r.sortedBy { it.left }.joinToString("   ") { it.text.trim() } }
}
