package com.pricealert.dossier.remote

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.ByteArrayOutputStream

/**
 * QR rendering for the pairing URL.
 *
 * One implementation used by both sides on purpose: the Remote Access pane draws
 * [bitmap] on the phone, and `GET /api/remote/qr.png` serves [png] of the very
 * same payload, so a code shown in a browser and the code on the screen always
 * mean the same thing.
 *
 * Error correction stays at M and the palette is the app's own bone-on-ink pair:
 * it scans reliably and looks like the rest of Yildirim.
 */
object QrCode {

    private const val DARK = 0xFF0A0A0A.toInt()
    private const val LIGHT = 0xFFE9E4D6.toInt()

    fun bitmap(text: String, sizePx: Int, dark: Int = DARK, light: Int = LIGHT): Bitmap? {
        if (text.isBlank()) return null
        val side = sizePx.coerceIn(96, 2048)
        return runCatching {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, side, side, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix[x, y]) dark else light
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    }

    fun png(text: String, sizePx: Int): ByteArray? {
        val image = bitmap(text, sizePx) ?: return null
        return runCatching {
            val output = ByteArrayOutputStream()
            image.compress(Bitmap.CompressFormat.PNG, 100, output)
            output.toByteArray()
        }.getOrNull().also { image.recycle() }
    }
}
