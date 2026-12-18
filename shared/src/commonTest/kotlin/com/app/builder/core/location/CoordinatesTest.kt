package com.app.builder.core.location

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.app.builder.test.TestCase

class CoordinatesTest: TestCase() {

    /** Verifies a latitude is any number within ±90 degrees, the limits included. */
    @Test
    fun isLatitude() = runUnitTest {
        listOf(-90.0, 0.0, 38.7223, 90.0).forEach { assertTrue(actual = it.isLatitude(), message = "$it") }
        listOf(-90.000001, 90.000001, 180.0, Double.NaN).forEach { assertFalse(actual = it.isLatitude(), message = "$it") }
    }

    /** Verifies a longitude is any number within ±180 degrees, the limits included. */
    @Test
    fun isLongitude() = runUnitTest {
        listOf(-180.0, -9.1393, 0.0, 180.0).forEach { assertTrue(actual = it.isLongitude(), message = "$it") }
        listOf(-180.000001, 180.000001, 360.0, Double.NaN).forEach { assertFalse(actual = it.isLongitude(), message = "$it") }
    }

    /** Verifies a coordinate is rounded to six decimal places, and one that already has six or fewer is kept. */
    @Test
    fun roundedCoordinate() = runUnitTest {
        assertEquals(expected = 38.722252, actual = 38.7222524.roundedCoordinate())
        assertEquals(expected = -9.139337, actual = (-9.1393366).roundedCoordinate())
        assertEquals(expected = 41.15, actual = 41.15.roundedCoordinate())
        assertEquals(expected = 0.0, actual = 0.0.roundedCoordinate())
    }
}
