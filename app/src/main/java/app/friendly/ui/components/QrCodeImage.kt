package app.friendly.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.friendly.network.QrCodeCodec

@Composable
fun QrCodeImage(content: String, modifier: Modifier = Modifier, size: Dp = 220.dp) {
    val bitmap = remember(content) {
        val pixels = QrCodeCodec.encodePixels(content)
        Bitmap.createBitmap(
            pixels, QrCodeCodec.DEFAULT_SIZE, QrCodeCodec.DEFAULT_SIZE, Bitmap.Config.ARGB_8888
        ).asImageBitmap()
    }
    Image(bitmap, contentDescription = "Pairing QR code", modifier = modifier.size(size))
}
