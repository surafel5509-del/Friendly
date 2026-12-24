package app.friendly.ui.connect

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import app.friendly.domain.PairingInvite
import app.friendly.network.QrCodeCodec
import java.io.File
import java.io.FileOutputStream

/** Shares a real PNG QR image and its invite URI through the system share sheet. */
class QrInviteShare(private val context: Context) {
    fun share(invite: PairingInvite) {
        val pixels = QrCodeCodec.encodePixels(invite.toUri())
        val bitmap = Bitmap.createBitmap(
            pixels, QrCodeCodec.DEFAULT_SIZE, QrCodeCodec.DEFAULT_SIZE, Bitmap.Config.ARGB_8888
        )
        try {
            val directory = File(context.cacheDir, "shared_invites").apply { mkdirs() }
            val file = File(directory, "${invite.sessionId}.png")
            FileOutputStream(file).use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    "Could not encode the invite QR image"
                }
            }
            val uri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, invite.toUri())
                clipData = ClipData.newUri(context.contentResolver, "Friendly invite", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, "Share Friendly invite")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(chooser)
        } finally {
            bitmap.recycle()
        }
    }
}
