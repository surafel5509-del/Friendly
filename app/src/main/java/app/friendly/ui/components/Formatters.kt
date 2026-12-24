package app.friendly.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) { value /= 1024.0; unit++ }
    return "%.1f %s".format(Locale.US, value, units[unit])
}

fun formatSpeed(bps: Double): String {
    if (bps <= 0.0) return "0 bps"
    val units = arrayOf("bps", "Kbps", "Mbps", "Gbps")
    var value = bps
    var unit = 0
    while (value >= 1000.0 && unit < units.lastIndex) { value /= 1000.0; unit++ }
    return "%.1f %s".format(Locale.US, value, units[unit])
}

fun formatDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) "%02d:%02d:%02d".format(hours, minutes, secs) else "%02d:%02d".format(minutes, secs)
}

fun formatDate(epochMillis: Long?): String = epochMillis?.let {
    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(it))
} ?: "Never"
