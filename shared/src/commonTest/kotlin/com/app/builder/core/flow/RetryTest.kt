package com.app.builder.core.flow

import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.app.builder.test.TestCase

class RetryTest: TestCase() {

    /** Verifies that a successful first attempt stops further retries. */
    @Test
    fun firstSuccessfulAttemptStopsRetrying() = runUnitTest {
        var attempts = 0

        val delivered = sendWithRetry(maxAttempts = 3, retryDelay = 1L) { attempts++ }

        assertTrue(actual = delivered)
        assertEquals(expected = 1, actual = attempts)
    }

    /** Verifies that delivery keeps retrying after transient failures until an attempt succeeds. */
    @Test
    fun retriesUntilAnAttemptSucceeds() = runUnitTest {
        var attempts = 0

        val delivered = sendWithRetry(maxAttempts = 3, retryDelay = 1L) {
            attempts++
            if (attempts < 3) error(message = "transient failure")
        }

        assertTrue(actual = delivered)
        assertEquals(expected = 3, actual = attempts)
    }

    /** Verifies that delivery gives up and reports failure once every attempt fails. */
    @Test
    fun givesUpAfterEveryAttemptFails() = runUnitTest {
        var attempts = 0

        val delivered = sendWithRetry(maxAttempts = 3, retryDelay = 1L) {
            attempts++
            error(message = "permanent failure")
        }

        assertFalse(actual = delivered)
        assertEquals(expected = 3, actual = attempts)
    }

    /** Verifies that an attempt failing with a cancellation while the caller is active counts as a failed attempt. */
    @Test
    fun cancellationThrownByAnAttemptCountsAsAFailure() = runUnitTest {
        var attempts = 0

        val delivered = sendWithRetry(maxAttempts = 3, retryDelay = 1L) {
            attempts++
            throw CancellationException("session closed")
        }

        assertFalse(actual = delivered)
        assertEquals(expected = 3, actual = attempts)
    }

    /** Verifies that a max attempts count of zero results in no delivery and no attempts made. */
    @Test
    fun noAttemptsMeansNoDelivery() = runUnitTest {
        var attempts = 0

        val delivered = sendWithRetry(maxAttempts = 0, retryDelay = 1L) { attempts++ }

        assertFalse(actual = delivered)
        assertEquals(expected = 0, actual = attempts)
    }

    /** Verifies that the wait between attempts doubles and stops growing at the maximum retry delay. */
    @Test
    fun retryDelayDoublesUpToTheMaximum() = runUnitTest {
        val attemptTimes = mutableListOf<Long>()

        val delivered = sendWithRetry(maxAttempts = 5, retryDelay = 100L, maxRetryDelay = 300L) {
            attemptTimes += testScheduler.currentTime
            error(message = "transient failure")
        }

        assertFalse(actual = delivered)
        assertEquals(expected = listOf(100L, 200L, 300L, 300L), actual = attemptTimes.zipWithNext { previous, next -> next - previous })
    }

    /** Verifies that the wait between attempts is multiplied by the multiplier, and stays the same with a multiplier of one. */
    @Test
    fun retryDelayFollowsTheMultiplier() = runUnitTest {
        val gentleTimes = mutableListOf<Long>()
        val constantTimes = mutableListOf<Long>()

        sendWithRetry(maxAttempts = 4, retryDelay = 100L, multiplier = 1.5) {
            gentleTimes += testScheduler.currentTime
            error(message = "transient failure")
        }
        sendWithRetry(maxAttempts = 4, retryDelay = 100L, multiplier = 1.0) {
            constantTimes += testScheduler.currentTime
            error(message = "transient failure")
        }

        assertEquals(expected = listOf(100L, 150L, 225L), actual = gentleTimes.zipWithNext { previous, next -> next - previous })
        assertEquals(expected = listOf(100L, 100L, 100L), actual = constantTimes.zipWithNext { previous, next -> next - previous })
    }

    /** Verifies that every wait moved by jitter stays within that fraction of the wait it was moved from. */
    @Test
    fun jitterKeepsEachWaitWithinItsFraction() = runUnitTest {
        val attemptTimes = mutableListOf<Long>()

        sendWithRetry(maxAttempts = 50, retryDelay = 1_000L, multiplier = 1.0, jitter = 0.2) {
            attemptTimes += testScheduler.currentTime
            error(message = "transient failure")
        }

        val waits = attemptTimes.zipWithNext { previous, next -> next - previous }
        assertTrue(actual = waits.all { it in 800L..1_200L })
        assertTrue(actual = waits.toSet().size > 1)
    }

    /** Verifies that a wait moved by jitter stays within that fraction of itself, and is unchanged without jitter. */
    @Test
    fun withJitterStaysWithinItsFraction() = runUnitTest {
        val waits = List(size = 100) { 1_000L.withJitter(jitter = 0.2) }

        assertTrue(actual = waits.all { it in 800L..1_200L })
        assertTrue(actual = waits.toSet().size > 1)
        assertEquals(expected = 1_000L, actual = 1_000L.withJitter(jitter = 0.0))
    }

    /** Verifies that a failure the retry condition rejects stops the attempts at once. */
    @Test
    fun rejectedFailureStopsRetrying() = runUnitTest {
        var attempts = 0

        val delivered = sendWithRetry(retryDelay = 1L, retryIf = { it !is IllegalStateException }) {
            attempts++
            error(message = "permanent failure")
        }

        assertFalse(actual = delivered)
        assertEquals(expected = 1, actual = attempts)
    }
}
