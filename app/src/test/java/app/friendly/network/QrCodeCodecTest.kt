package app.friendly.network

import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class QrCodeCodecTest {
    @Test fun `generated invite QR can be decoded from pixels`() {
        val invite = "friendly://pair/${UUID.randomUUID()}?code=23456789ABCDEFGHJKMNP"
        val pixels = QrCodeCodec.encodePixels(invite, 256)
        assertEquals(invite, QrCodeCodec.decodePixels(256, 256, pixels))
    }

    @Test fun `blank and invalid images do not produce an invite`() {
        assertNull(QrCodeCodec.decodePixels(0, 0, intArrayOf()))
        assertNull(QrCodeCodec.decodePixels(2, 2, IntArray(4) { 0xFFFFFFFF.toInt() }))
        assertNull(QrCodeCodec.decodePixels(2, 2, IntArray(3)))
        assertNull(QrCodeCodec.decodePixels(Int.MAX_VALUE, 2, IntArray(0)))
    }

    @Test fun `non QR barcodes are not returned as invite contents`() {
        val matrix = MultiFormatWriter().encode("not-a-friendly-invite", BarcodeFormat.CODE_128, 256, 128)
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            val x = index % matrix.width
            val y = index / matrix.width
            if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        assertNull(QrCodeCodec.decodePixels(matrix.width, matrix.height, pixels))
    }
}
