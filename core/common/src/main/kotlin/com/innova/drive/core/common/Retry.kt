package com.innova.drive.core.common

import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * Exponential backoff with full jitter. Used for stream reconnection and transient API errors.
 * delay(n) = random(0, min(maxDelay, base * 2^n))
 */
class Backoff(
    private val baseDelayMs: Long = 1_000,
    private val maxDelayMs: Long = 30_000,
    private val random: Random = Random.Default,
) {
    fun delayFor(attempt: Int): Long {
        val exp = baseDelayMs * (1L shl attempt.coerceIn(0, 20))
        val cap = min(maxDelayMs, exp)
        return random.nextLong(cap / 2, cap + 1)
    }
}

suspend fun <T> retryWithBackoff(
    maxAttempts: Int = 3,
    backoff: Backoff = Backoff(),
    shouldRetry: (Throwable) -> Boolean = { true },
    block: suspend (attempt: Int) -> T,
): T {
    var last: Throwable? = null
    repeat(maxAttempts) { attempt ->
        try {
            return block(attempt)
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Throwable) {
            last = t
            if (!shouldRetry(t) || attempt == maxAttempts - 1) throw t
            delay(backoff.delayFor(attempt))
        }
    }
    throw last ?: IllegalStateException("retry exhausted")
}
