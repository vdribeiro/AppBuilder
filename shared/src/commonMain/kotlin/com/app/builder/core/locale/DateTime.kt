package com.app.builder.core.locale

import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import com.app.builder.core.locale.DateTime.clock
import com.app.builder.core.locale.DateTime.timeSource

/** Date and time sources. */
object DateTime {
    /** The source of [Instant] values. */
    @Volatile
    var clock: Clock = Clock.System

    /** The source of time for measuring time intervals. */
    @Volatile
    var timeSource: TimeSource = TimeSource.Monotonic
}

/** The [Instant] of the Unix epoch, `1970-01-01T00:00:00Z`. */
val Instant.Companion.UNIX_EPOCH: Instant
    get() = fromEpochSeconds(epochSeconds = 0)

/**
 * Returns the current time [Instant].
 *
 * @return The current [Instant].
 */
fun now(): Instant = clock.now()

/**
 * Returns the current number of milliseconds since the Unix epoch.
 *
 * @return The current timestamp in milliseconds.
 */
fun epoch(): Long = now().toEpochMilliseconds()

/**
 * Marks a point in time on the [timeSource].
 *
 * @return The [TimeMark] representing the marked point in time.
 */
fun markNow(): TimeMark = timeSource.markNow()

/**
 * Parses a string representation of an [Instant] into an [Instant] object.
 *
 * @return The parsed [Instant] object, or null if parsing fails.
 */
fun String.toInstant(): Instant? = runCatching { Instant.parse(input = this) }.getOrNull()

/**
 * Converts an epoch in milliseconds into an [Instant].
 *
 * @return The [Instant] of the epoch milliseconds.
 */
fun Long.toInstant(): Instant = Instant.fromEpochMilliseconds(epochMilliseconds = this)

/**
 * Returns the device's time zone.
 *
 * @return The [TimeZone] of the device.
 */
fun timeZone(): TimeZone = TimeZone.currentSystemDefault()

/**
 * Converts an [Instant] into a [LocalDateTime] in the device's time zone.
 *
 * @return The date and time of the [Instant] in the device's time zone.
 */
fun Instant.toLocalDateTime(): LocalDateTime = toLocalDateTime(timeZone = timeZone())

/**
 * Converts a [LocalDateTime] in the device's time zone into an [Instant].
 *
 * @return The [Instant] of the date and time in the device's time zone.
 */
fun LocalDateTime.toInstant(): Instant = toInstant(timeZone = timeZone())
