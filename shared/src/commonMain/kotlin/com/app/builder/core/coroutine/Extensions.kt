package com.app.builder.core.coroutine

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import com.app.builder.core.telemetry.Telemetry

/**
 * Calls the given [block] and wraps its outcome in a [Result], rethrowing the cancellation of the calling coroutine.
 * A [CancellationException] thrown by [block] while the calling coroutine is still active is wrapped as a failure.
 *
 * @param T The type returned by [block].
 * @param block The block to call.
 * @return A [Result] holding the value returned by [block], or the exception it threw.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend inline fun <T> runSuspendCatching(block: () -> T): Result<T> =
    runCatching(block = block).onFailure { if (it is CancellationException) currentCoroutineContext().ensureActive() }

/**
 * Runs [block] on [context] and reports a failure to [Telemetry].
 *
 * @param T The type returned by [block].
 * @param context The context to run [block] on.
 * @param tag The tag of the failure report.
 * @param message The message of the failure report.
 * @param default The result when [block] throws.
 * @param block The block to run.
 * @return The value returned by [block], or [default] if it throws.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend fun <T> runCatchingWithContext(
    context: CoroutineContext,
    tag: String,
    message: String,
    default: T,
    block: suspend () -> T
): T = withContext(context = context) {
    runSuspendCatching {
        block()
    }.onFailure {
        Telemetry.error(tag = tag, message = message, throwable = it)
    }.getOrDefault(defaultValue = default)
}
