package com.app.builder.core.coroutine

import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * Attempts [block] up to [maxAttempts] times, waiting between failed attempts.
 * The wait starts at [retryDelay], is multiplied by [multiplier] after each failed attempt up to [maxRetryDelay], and each wait is randomly moved by up to [jitter] of itself in either direction.
 * A failure that [retryIf] rejects stops the attempts.
 *
 * @param maxAttempts The maximum number of attempts.
 * @param retryDelay The initial wait between attempts, in milliseconds.
 * @param maxRetryDelay The longest wait between attempts before [jitter] is applied, in milliseconds.
 * @param multiplier The factor the wait is multiplied by after each failed attempt: 2 doubles it, 1 keeps it constant.
 * @param jitter The largest fraction of a wait it is randomly moved by, from 0 for none up to 1.
 * @param retryIf Whether a failure is attempted again.
 * @param block The attempt to execute, throwing on failure.
 * @return `true` as soon as an attempt succeeds, `false` once every attempt has failed or a failure was not attempted again.
 */
suspend fun retry(
    maxAttempts: Int = Int.MAX_VALUE,
    retryDelay: Long,
    maxRetryDelay: Long = Long.MAX_VALUE,
    multiplier: Double = 2.0,
    jitter: Double = 0.0,
    retryIf: (Throwable) -> Boolean = { true },
    block: suspend () -> Unit
): Boolean {
    var delayMillis = retryDelay.toDouble()
    repeat(times = maxAttempts) { attempt ->
        runSuspendCatching {
            block()
            return true
        }.onFailure {
            if (!retryIf(it)) return false
            if (attempt < maxAttempts - 1) {
                delay(timeMillis = delayMillis.toLong().withJitter(jitter = jitter))
                delayMillis = (delayMillis * multiplier).coerceAtMost(maximumValue = maxRetryDelay.toDouble())
            }
        }
    }
    return false
}

/**
 * Moves this wait at random by up to [jitter] of itself in either direction, with [jitter] kept between 0 and 1.
 *
 * @receiver The wait, in milliseconds.
 * @param jitter The largest fraction the wait is moved by, from 0 for none up to 1.
 * @return The moved wait, in milliseconds.
 */
fun Long.withJitter(jitter: Double): Long =
    jitter.coerceIn(minimumValue = 0.0, maximumValue = 1.0).let { if (it > 0.0) (this * Random.nextDouble(from = 1.0 - it, until = 1.0 + it)).toLong() else this }
