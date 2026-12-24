package app.friendly.network

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter

/** Shared QR generation and pixel decoding for Compose display, sharing, and gallery invites. */
object QrCodeCodec {
    const val DEFAULT_SIZE: Int = 512
    private const val BLACK: Int = 0xFF000000.toInt()
    private const val WHITE: Int = 0xFFFFFFFF.toInt()

    fun encodePixels(content: String, size: Int = DEFAULT_SIZE): IntArray {
        require(content.isNotBlank()) { "QR content cannot be empty" }
        require(size in 128..2048) { "QR size must be between 128 and 2048 pixels" }
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
        return IntArray(size * size) { index ->
            val x = index % size
            val y = index / size
            if (matrix[x, y]) BLACK else WHITE
        }
    }

    /** Returns null for an unreadable image or a non-QR bitmap. */
    fun decodePixels(width: Int, height: Int, pixels: IntArray): String? {
        if (width <= 0 || height <= 0 || width > Int.MAX_VALUE / height) return null
        if (pixels.size != width * height) return null
        return runCatching {
            val source = RGBLuminanceSource(width, height, pixels)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val hints = mapOf<DecodeHintType, Any>(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
            // decode(BinaryBitmap) clears hints; pass them directly to preserve QR-only decoding.
            MultiFormatReader().decode(bitmap, hints).text
        }.getOrNull()
    }
}
