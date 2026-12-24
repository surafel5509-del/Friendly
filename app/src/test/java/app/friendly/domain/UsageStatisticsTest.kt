package app.friendly.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageStatisticsTest {
    @Test fun `rates come from counter deltas`() {
        val statistics = UsageStatistics(windowSizeMillis = 10_000)
        statistics.update(1_000, 500, 0)
        val snapshot = statistics.update(3_000, 1_500, 2_000)
        assertEquals(1_000.0, snapshot.downloadBps, 0.001)
        assertEquals(500.0, snapshot.uploadBps, 0.001)
        assertEquals(3_000, snapshot.rxBytes)
    }

    @Test fun `counter reset does not produce negative rate`() {
        val statistics = UsageStatistics()
        statistics.update(9_000, 9_000, 0)
        val snapshot = statistics.update(10, 10, 1_000)
        assertEquals(0.0, snapshot.downloadBps, 0.001)
        assertEquals(0.0, snapshot.uploadBps, 0.001)
    }
}
