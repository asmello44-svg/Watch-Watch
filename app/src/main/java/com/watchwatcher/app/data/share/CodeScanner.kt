package com.watchwatcher.app.data.share

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

sealed interface ScanResult {
    data class Read(val text: String) : ScanResult
    data object Cancelled : ScanResult
    data class Problem(val message: String) : ScanResult
}

/** Opens a camera screen that reads one QR code. */
fun interface CodeScanner {
    fun scan(context: Context, onResult: (ScanResult) -> Unit)
}

/** Google's own scanner, part of Play services: its camera screen, so the app itself never uses the camera. */
class PlayServicesCodeScanner : CodeScanner {
    override fun scan(context: Context, onResult: (ScanResult) -> Unit) {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) {
            onResult(ScanResult.Problem("Scanning needs Google Play services, which this device doesn't have"))
            return
        }
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { code -> onResult(code.rawValue?.let(ScanResult::Read) ?: ScanResult.Problem("Couldn't read that code")) }
            .addOnCanceledListener { onResult(ScanResult.Cancelled) }
            .addOnFailureListener { e ->
                val gettingReady = (e as? MlKitException)?.errorCode == MlKitException.UNAVAILABLE
                onResult(ScanResult.Problem(if (gettingReady) "Google is still setting up its scanner. Try again in a minute." else "Couldn't open the scanner"))
            }
    }
}
