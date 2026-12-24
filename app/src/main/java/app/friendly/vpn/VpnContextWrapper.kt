package app.friendly.vpn

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build

/** Redirects GoBackend's service start to our foreground-aware subclass. */
class VpnContextWrapper(base: Context) : ContextWrapper(base) {
    override fun startService(service: Intent?): android.content.ComponentName? {
        if (service == null) return null
        val foregroundIntent = Intent(service).setClass(this, FriendlyVpnService::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            baseContext.startForegroundService(foregroundIntent)
        } else {
            baseContext.startService(foregroundIntent)
        }
    }
}
