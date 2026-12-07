package com.olibrauma.dipteracore.ui.qr

import com.google.mlkit.common.MlKitException
import com.olibrauma.dipteracore.engine.problem.ScannerFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Sorting scan failures. **Something that was only closed is not shown as a failure.**
 *
 * Closing with back makes the library return a failure (code 13), not a cancellation.
 */
class QrScanOutcomeTest {

    private fun mlKit(code: Int) = MlKitException("Failed to scan code.", code)

    @Test
    fun `closed without saying anything is only closed`() {
        assertNull(QrScanner.classify(mlKit(QrScanner.NO_RESULT)))
    }

    @Test
    fun `returning a cancellation is only closed`() {
        assertNull(QrScanner.classify(mlKit(MlKitException.CODE_SCANNER_CANCELLED)))
        assertNull(QrScanner.classify(mlKit(MlKitException.CANCELLED)))
    }

    @Test
    fun `a failure with a known reason returns that reason`() {
        assertEquals(
            ScannerFailure.PREPARING,
            QrScanner.classify(mlKit(MlKitException.CODE_SCANNER_UNAVAILABLE)),
        )
        assertEquals(
            ScannerFailure.PLAY_SERVICES_OUTDATED,
            QrScanner.classify(mlKit(MlKitException.CODE_SCANNER_GOOGLE_PLAY_SERVICES_VERSION_TOO_OLD)),
        )
    }

    @Test
    fun `other failures return as failures`() {
        assertEquals(
            ScannerFailure.OTHER,
            QrScanner.classify(mlKit(MlKitException.CODE_SCANNER_PIPELINE_INFERENCE_ERROR)),
        )
        assertEquals(ScannerFailure.OTHER, QrScanner.classify(IllegalStateException("x")))
    }
}
