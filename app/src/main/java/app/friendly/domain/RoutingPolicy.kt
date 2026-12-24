package app.friendly.domain

/** Route selection based only on fresh, successful connectivity checks. */
object RoutingPolicy {
    private const val MAX_PROBE_AGE_MILLIS = 30_000L

    fun select(
        direct: ProbeResult?,
        relay: ProbeResult?,
        nowEpochMillis: Long
    ): ConnectionMethod {
        fun usable(result: ProbeResult?, method: ConnectionMethod): Boolean =
            result != null && result.method == method && result.reachable &&
                result.packetLossPercent < 25.0 &&
                nowEpochMillis - result.checkedAtEpochMillis in 0..MAX_PROBE_AGE_MILLIS

        // Direct is preferred whenever its latest probe is healthy. Relay is only a fallback.
        if (usable(direct, ConnectionMethod.DIRECT)) return ConnectionMethod.DIRECT
        if (usable(relay, ConnectionMethod.RELAY)) return ConnectionMethod.RELAY
        return ConnectionMethod.UNKNOWN
    }
}
