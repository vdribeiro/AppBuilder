package com.app.builder.domain.gateway.timepunch

import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid
import com.app.builder.domain.timepunch.TimePunch

/**
 * A shift of a user: the time between two consecutive time punches, the first starting it and the second ending it.
 *
 * @property start The time punch that starts the shift.
 * @property end The time punch that ends the shift, or `null` while the shift is in progress.
 * @property from The start of the part of the shift inside the reported range.
 * @property to The end of the part of the shift inside the reported range.
 * @property tooLong Whether the whole shift lasts longer than the longest shift allowed. An in-progress shift lasts until now.
 */
data class Shift(
    val start: TimePunch,
    val end: TimePunch?,
    val from: Instant,
    val to: Instant,
    val tooLong: Boolean,
) {
    /** The time of the shift inside the reported range. */
    val duration: Duration get() = to - from
}

/**
 * The working hours of a user over a range.
 *
 * @property shifts The shifts with time inside the range, from the first to the last.
 * @property total The time of the ended [shifts] inside the range.
 */
data class WorkingHours(
    val shifts: List<Shift> = emptyList(),
    val total: Duration = Duration.ZERO,
)

/**
 * Computes the working hours of a user from these time punches.
 * The user's time punches that are not deleted are paired in time order, starting at the user's first one: the first of each pair starts a shift and the second ends it.
 * A last time punch without a pair starts a shift in progress, which lasts until [now] and is left out of the total.
 * A shift is cut at the edges of the range, and left out when none of it is inside the range.
 *
 * @param userUuid The UUID of the user.
 * @param from The start of the range.
 * @param to The end of the range.
 * @param maxShift The longest shift allowed, or `null` for no limit.
 * @param now The current time.
 * @return The [WorkingHours] of the user between [from] and [to].
 */
fun List<TimePunch>.toWorkingHours(
    userUuid: Uuid,
    from: Instant,
    to: Instant,
    maxShift: Duration?,
    now: Instant,
): WorkingHours {
    val shifts = filter { it.userUuid == userUuid && it.deletedAt == null }
        .sortedBy { it.time }
        .chunked(size = 2)
        .mapNotNull { pair ->
            val start = pair.first()
            val end = pair.getOrNull(index = 1)
            val endTime = end?.time ?: maxOf(a = now, b = start.time)
            val shiftFrom = maxOf(a = start.time, b = from)
            val shiftTo = minOf(a = endTime, b = to)
            if (shiftTo <= shiftFrom) return@mapNotNull null
            Shift(
                start = start,
                end = end,
                from = shiftFrom,
                to = shiftTo,
                tooLong = maxShift != null && endTime - start.time > maxShift
            )
        }
    val total = shifts
        .filter { it.end != null }
        .fold(initial = Duration.ZERO) { sum, shift -> sum + shift.duration }
    return WorkingHours(shifts = shifts, total = total)
}
