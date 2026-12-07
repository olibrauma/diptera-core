package com.olibrauma.dipteracore.ui.qr

import android.content.Context
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.olibrauma.dipteracore.engine.problem.ScannerFailure

/** Launches Google Play services' code scanner. Play services shows the full-screen UI, and no camera permission is needed. */
class QrScanner(context: Context) {

    private val client = GmsBarcodeScanning.getClient(
        context,
        GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build(),
    )

    /**
     * @param onScanned The content of the QR code read. An empty string for a QR code with no content.
     * @param onCancelled The user closed it. Show nothing.
     * @param onFailed Failures worth reporting, such as while getting the module or an unsupported device.
     */
    fun start(
        onScanned: (String) -> Unit,
        onCancelled: () -> Unit,
        onFailed: (ScannerFailure) -> Unit,
    ) {
        client.startScan()
            .addOnSuccessListener { barcode -> onScanned(barcode.rawValue.orEmpty()) }
            .addOnCanceledListener { onCancelled() }
            .addOnFailureListener { e ->
                when (val outcome = classify(e)) {
                    null -> onCancelled()
                    else -> onFailed(outcome)
                }
            }
    }

    companion object {

        /**
         * Sorts what arrived as a failure. **Null if it was just closed.**
         *
         * Closing does not arrive in one form (confirmed with play-services-code-scanner 16.1.0):
         *
         * - If the scanning screen returns saying "closed", the task is cancelled (`addOnCanceledListener`)
         * - **If it returns showing nothing, an [MlKitException] with [NO_RESULT].** Closing with back does this, and
         *   the message is "Failed to scan code." Showing it as a failure would show an error just for closing
         * - A literal cancellation value from older versions or other paths
         *
         * Only failures with a known reason are returned, with that reason.
         */
        fun classify(e: Exception): ScannerFailure? = when {
            e is MlKitException -> when (e.errorCode) {
                NO_RESULT,
                MlKitException.CODE_SCANNER_CANCELLED,
                MlKitException.CANCELLED,
                -> null
                MlKitException.CODE_SCANNER_UNAVAILABLE -> ScannerFailure.PREPARING
                MlKitException.CODE_SCANNER_GOOGLE_PLAY_SERVICES_VERSION_TOO_OLD ->
                    ScannerFailure.PLAY_SERVICES_OUTDATED
                else -> ScannerFailure.OTHER
            }
            e is ApiException && e.statusCode == CommonStatusCodes.CANCELED -> null
            else -> ScannerFailure.OTHER
        }

        /**
         * The value when the scanning screen returns with neither a result nor a failure reason.
         *
         * The library puts in [CommonStatusCodes.ERROR] as a default.
         */
        const val NO_RESULT = CommonStatusCodes.ERROR
    }
}
