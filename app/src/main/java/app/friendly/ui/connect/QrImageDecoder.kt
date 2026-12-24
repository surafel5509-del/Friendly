package app.friendly.ui.connect

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.friendly.network.QrCodeCodec
import java.io.InputStream

/** Decodes a user-selected image without requesting broad photo or storage permission. */
class QrImageDecoder(private val context: Context) {
    fun decode(uri: Uri): String? {
        var bitmap: Bitmap? = null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // Bounds-only decoding intentionally returns null; the options are what matter here.
            open(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while ((bounds.outWidth / sampleSize > MAX_DIMENSION ||
                    bounds.outHeight / sampleSize > MAX_DIMENSION) && sampleSize < 1024
            ) sampleSize *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            bitmap = open(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
            val width = bitmap!!.width
            val height = bitmap!!.height
            if (width <= 0 || height <= 0 || width.toLong() * height > MAX_PIXELS) {
                return null
            }
            val pixels = IntArray(width * height)
            bitmap!!.getPixels(pixels, 0, width, 0, 0, width, height)
            QrCodeCodec.decodePixels(width, height, pixels)
        } catch (_: Exception) {
            null
        } finally {
            bitmap?.recycle()
        }
    }

    private fun open(uri: Uri): InputStream? = context.contentResolver.openInputStream(uri)

    private companion object {
        const val MAX_DIMENSION = 2048
        const val MAX_PIXELS = 4_194_304L
    }
}
