package app.friendly.domain

import kotlin.math.min
import kotlin.random.Random

/** Bounded exponential backoff with jitter; background work is never an unbounded retry loop. */
class ReconnectPolicy(
    private val maxAttempts: Int = 5,
    private val initialDelayMillis: Long = 2_000L,
    private val random: Random = Random.Default
) {
    fun delayFor(attempt: Int): Long {
        require(attempt >= 0)
        if (attempt >= maxAttempts) return Long.MAX_VALUE
        val exponential = min(initialDelayMillis shl attempt.coerceAtMost(20), 60_000L)
        val jitter = if (exponential <= 1L) 0L else random.nextLong(exponential / 4L + 1L)
        return exponential + jitter
    }

    fun shouldReconnect(attempt: Int): Boolean = attempt < maxAttempts
}
