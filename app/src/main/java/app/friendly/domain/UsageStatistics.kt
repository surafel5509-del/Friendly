package app.friendly.domain

import java.util.ArrayDeque

/** Calculates rates from WireGuard's cumulative counters; no synthetic traffic is generated. */
class UsageStatistics(
    private val windowSizeMillis: Long = 5_000L,
    private val maxSamples: Int = 12
) {
    private data class Sample(val at: Long, val rx: Long, val tx: Long)

    private var previousRx: Long? = null
    private var previousTx: Long? = null
    private val samples = ArrayDeque<Sample>()

    @Synchronized
    fun update(rxBytes: Long, txBytes: Long, sampledAt: Long, handshakeAt: Long = 0L): UsageSnapshot {
        require(rxBytes >= 0 && txBytes >= 0) { "Counters cannot be negative" }
        val oldRx = previousRx
        val oldTx = previousTx
        if ((oldRx != null && rxBytes < oldRx) || (oldTx != null && txBytes < oldTx)) {
            // A reset starts a new measurement window instead of producing a negative rate.
            samples.clear()
        }
        previousRx = rxBytes
        previousTx = txBytes
        samples.addLast(Sample(sampledAt, rxBytes, txBytes))
        while (samples.size > maxSamples ||
            (samples.size > 1 && sampledAt - samples.first().at > windowSizeMillis)
        ) samples.removeFirst()

        val first = samples.first()
        val elapsed = sampledAt - first.at
        val download = if (elapsed > 0 && rxBytes >= first.rx) {
            (rxBytes - first.rx) * 1000.0 / elapsed
        } else 0.0
        val upload = if (elapsed > 0 && txBytes >= first.tx) {
            (txBytes - first.tx) * 1000.0 / elapsed
        } else 0.0
        return UsageSnapshot(rxBytes, txBytes, download, upload, handshakeAt, sampledAt)
    }

    @Synchronized
    fun reset() {
        previousRx = null
        previousTx = null
        samples.clear()
    }
}
