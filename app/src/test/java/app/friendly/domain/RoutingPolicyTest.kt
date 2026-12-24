package app.friendly.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class RoutingPolicyTest {
    private fun probe(method: ConnectionMethod, reachable: Boolean = true, at: Long = 1_000) =
        ProbeResult(method, reachable, latencyMs = 20, packetLossPercent = 0.0, checkedAtEpochMillis = at)

    @Test fun `direct is preferred only after a fresh probe`() {
        assertEquals(ConnectionMethod.DIRECT, RoutingPolicy.select(probe(ConnectionMethod.DIRECT), probe(ConnectionMethod.RELAY), 1_100))
        assertEquals(ConnectionMethod.UNKNOWN, RoutingPolicy.select(null, null, 1_100))
        assertEquals(ConnectionMethod.RELAY, RoutingPolicy.select(probe(ConnectionMethod.DIRECT, false), probe(ConnectionMethod.RELAY), 1_100))
    }

    @Test fun `stale probes cannot select a route`() {
        assertEquals(ConnectionMethod.UNKNOWN, RoutingPolicy.select(probe(ConnectionMethod.DIRECT), null, 100_000))
    }
}
