package com.olibrauma.dipteracore.ui.qr

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.olibrauma.dipteracore.ui.common.text

/** Draws a string as a QR code. Play services reads them; ZXing draws them. */
object QrEncoder {

    /** @param size Pixels per side. */
    fun encode(text: String, size: Int): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(
            text,
            BarcodeFormat.QR_CODE,
            size,
            size,
            mapOf(
                // The lowest correction level, L. It is only shown on screen to be read, so the modules stay coarse.
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
                EncodeHintType.MARGIN to QUIET_ZONE,
                // Without this, ZXing may add a header indicating ISO-8859-1.
                EncodeHintType.CHARACTER_SET to "UTF-8",
            ),
        )

        // Only the modules are painted opaque; the rest is transparent. The drawer picks the color from the color scheme (the surface too).
        val pixels = IntArray(matrix.width * matrix.height)
        for (y in 0 until matrix.height) {
            val row = y * matrix.width
            for (x in 0 until matrix.width) {
                pixels[row + x] = if (matrix.get(x, y)) Color.BLACK else Color.TRANSPARENT
            }
        }
        createBitmap(matrix.width, matrix.height).apply {
            setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
        }
    }.getOrNull()

    private const val QUIET_ZONE = 4
}
