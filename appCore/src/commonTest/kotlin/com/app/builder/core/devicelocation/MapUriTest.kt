package com.app.builder.core.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.app.builder.test.TestCase

class MapUriTest: TestCase() {

    /** Verifies that there is no map uri without both coordinates and with a blank address. */
    @Test
    fun nothingToShow() = runUnitTest {
        assertNull(actual = mapUri(latitude = null, longitude = null, address = null))
        assertNull(actual = mapUri(latitude = 41.1579, longitude = null, address = " "))
        assertNull(actual = webMapUri(latitude = null, longitude = -8.6291, address = ""))
    }

    /** Verifies that both coordinates are shown as a point, ahead of the address. */
    @Test
    fun coordinatesComeFirst() = runUnitTest {
        assertEquals(
            expected = "https://www.google.com/maps/search/?api=1&query=41.1579,-8.6291",
            actual = webMapUri(latitude = 41.1579, longitude = -8.6291, address = "Rua de Santa Catarina 1")
        )
        val uri = assertNotNull(actual = mapUri(latitude = 41.1579, longitude = -8.6291, address = "Rua de Santa Catarina 1"))
        assertTrue(actual = "41.1579" in uri && "-8.6291" in uri && "Catarina" !in uri, message = uri)
    }

    /** Verifies that the address is searched for, url-encoded with its accented and reserved characters, when a coordinate is missing. */
    @Test
    fun addressIsTheFallback() = runUnitTest {
        assertEquals(
            expected = "https://www.google.com/maps/search/?api=1&query=Rua%20de%20Santa%20Catarina%201%2C%20Porto",
            actual = webMapUri(latitude = null, longitude = null, address = " Rua de Santa Catarina 1, Porto ")
        )
        val uri = assertNotNull(actual = mapUri(latitude = 41.1579, longitude = null, address = "Rua de Santa Catarina 1, Porto"))
        assertTrue(actual = uri.endsWith(suffix = "Rua%20de%20Santa%20Catarina%201%2C%20Porto"), message = uri)
        assertEquals(
            expected = "https://www.google.com/maps/search/?api=1&query=Pra%C3%A7a%20da%20Rep%C3%BAblica%20%26%20S%C3%A9%3D1",
            actual = webMapUri(latitude = null, longitude = null, address = "Praça da República & Sé=1")
        )
    }
}
