package com.app.builder.domain.gateway.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.test.TestCase

class WorkingHoursTest: TestCase() {

    /** The user the working hours are computed for. */
    private val userUuid = uuid()

    /** The start of the reported range. */
    private val from = Instant.parse(input = "2020-01-01T00:00:00Z")

    /** The end of the reported range. */
    private val to = Instant.parse(input = "2020-01-08T00:00:00Z")

    /**
     * Builds a time punch of the user.
     *
     * @param time The time of the punch, as a UTC ISO-8601 string.
     * @return The [TimePunch].
     */
    private fun punch(time: String): TimePunch = TimePunch(userUuid = userUuid, time = Instant.parse(input = time))

    /**
     * Computes the working hours of the user over the range from these time punches, with a longest shift of eight hours.
     *
     * @param maxShift The longest shift allowed, or `null` for no limit.
     * @param now The current time, as a UTC ISO-8601 string.
     * @return The [WorkingHours].
     */
    private fun List<TimePunch>.workingHours(maxShift: Duration? = 8.hours, now: String = "2020-01-08T00:00:00Z"): WorkingHours =
        toWorkingHours(userUuid = userUuid, from = from, to = to, maxShift = maxShift, now = Instant.parse(input = now))

    /** Verifies that punches given out of order are paired in time order, across midnight, and that their shifts add up to the total. */
    @Test
    fun pairsPunchesAcrossMidnight() = runUnitTest {
        val punches = listOf(
            punch(time = "2020-01-03T06:00:00Z"),
            punch(time = "2020-01-01T22:00:00Z"),
            punch(time = "2020-01-02T22:00:00Z"),
            punch(time = "2020-01-02T06:00:00Z"),
        )

        val workingHours = punches.workingHours()

        assertEquals(expected = 2, actual = workingHours.shifts.size)
        assertEquals(expected = listOf(8.hours, 8.hours), actual = workingHours.shifts.map { it.duration })
        assertEquals(expected = Instant.parse(input = "2020-01-01T22:00:00Z"), actual = workingHours.shifts.first().from)
        assertEquals(expected = Instant.parse(input = "2020-01-02T06:00:00Z"), actual = workingHours.shifts.first().to)
        assertTrue(actual = workingHours.shifts.none { it.tooLong })
        assertEquals(expected = 16.hours, actual = workingHours.total)
    }

    /** Verifies that a shift longer than the longest shift allowed is marked too long and still counted, and that no shift is marked without a limit. */
    @Test
    fun marksShiftsLongerThanTheLimit() = runUnitTest {
        val punches = listOf(
            punch(time = "2020-01-01T22:00:00Z"),
            punch(time = "2020-01-02T14:30:00Z"),
            punch(time = "2020-01-03T22:00:00Z"),
            punch(time = "2020-01-04T06:00:00Z"),
        )

        val workingHours = punches.workingHours()

        assertEquals(expected = listOf(true, false), actual = workingHours.shifts.map { it.tooLong })
        assertEquals(expected = 24.hours + 30.minutes, actual = workingHours.total)
        assertTrue(actual = punches.workingHours(maxShift = null).shifts.none { it.tooLong })
    }

    /** Verifies that a last punch without a pair starts a shift in progress, which lasts until now, is left out of the total and is marked too long once it passes the limit. */
    @Test
    fun lastPunchWithoutAPairIsInProgress() = runUnitTest {
        val punches = listOf(
            punch(time = "2020-01-01T08:00:00Z"),
            punch(time = "2020-01-01T16:00:00Z"),
            punch(time = "2020-01-02T08:00:00Z"),
        )

        val workingHours = punches.workingHours(now = "2020-01-02T10:00:00Z")
        val inProgress = workingHours.shifts.last()

        assertEquals(expected = 2, actual = workingHours.shifts.size)
        assertNull(actual = inProgress.end)
        assertEquals(expected = 2.hours, actual = inProgress.duration)
        assertFalse(actual = inProgress.tooLong)
        assertEquals(expected = 8.hours, actual = workingHours.total)
        assertTrue(actual = punches.workingHours(now = "2020-01-02T17:00:00Z").shifts.last().tooLong)
    }

    /** Verifies that pairing starts at the user's first punch, before the range, that a shift is cut at the edges of the range, and that a shift outside the range is left out. */
    @Test
    fun cutsShiftsAtTheRange() = runUnitTest {
        val punches = listOf(
            punch(time = "2019-12-30T08:00:00Z"),
            punch(time = "2019-12-30T16:00:00Z"),
            punch(time = "2019-12-31T20:00:00Z"),
            punch(time = "2020-01-01T04:00:00Z"),
            punch(time = "2020-01-07T20:00:00Z"),
            punch(time = "2020-01-08T04:00:00Z"),
            punch(time = "2020-01-09T08:00:00Z"),
        )

        val workingHours = punches.workingHours(now = "2020-01-09T09:00:00Z")

        assertEquals(expected = 2, actual = workingHours.shifts.size)
        assertEquals(expected = from, actual = workingHours.shifts.first().from)
        assertEquals(expected = to, actual = workingHours.shifts.last().to)
        assertEquals(expected = listOf(4.hours, 4.hours), actual = workingHours.shifts.map { it.duration })
        assertTrue(actual = workingHours.shifts.none { it.tooLong })
        assertEquals(expected = 8.hours, actual = workingHours.total)
    }

    /** Verifies that deleted punches and the punches of other users are ignored. */
    @Test
    fun ignoresDeletedPunchesAndOtherUsers() = runUnitTest {
        val punches = listOf(
            punch(time = "2020-01-01T08:00:00Z"),
            punch(time = "2020-01-01T10:00:00Z").copy(deletedAt = Instant.parse(input = "2020-01-01T11:00:00Z")),
            punch(time = "2020-01-01T12:00:00Z").copy(userUuid = uuid()),
            punch(time = "2020-01-01T16:00:00Z"),
        )

        val workingHours = punches.workingHours()

        assertEquals(expected = listOf(8.hours), actual = workingHours.shifts.map { it.duration })
        assertEquals(expected = 8.hours, actual = workingHours.total)
        assertEquals(expected = WorkingHours(), actual = emptyList<TimePunch>().workingHours())
    }
}
