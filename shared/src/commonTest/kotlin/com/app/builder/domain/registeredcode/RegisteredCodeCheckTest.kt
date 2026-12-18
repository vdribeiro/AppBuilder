package com.app.builder.domain.registeredcode

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.domain.EntityType
import com.app.builder.test.TestCase

class RegisteredCodeCheckTest: TestCase() {

    /** A registered code that stays in a place. */
    private val placed = RegisteredCode(identifier = "04PLACED", instruction = RegisteredCode.Instruction.CREATE, entityType = EntityType.TIME_PUNCH, latitude = 38.7223, longitude = -9.1393)

    /** A registered code without a place. */
    private val moving = placed.copy(identifier = "04MOVING", latitude = null, longitude = null)

    /**
     * Checks a code against [registeredCodes] within 100 meters.
     *
     * @param registeredCodes The registered codes of the instruction.
     * @param identifier The identifier of the code.
     * @param latitude The latitude of the place the code is in.
     * @param longitude The longitude of the place the code is in.
     * @return The result of the check.
     */
    private fun check(registeredCodes: List<RegisteredCode>, identifier: String?, latitude: Double? = null, longitude: Double? = null): RegisteredCodeCheck =
        registeredCodes.check(type = RegisteredCode.Type.NFC, identifier = identifier, latitude = latitude, longitude = longitude, radius = 100)

    /** Verifies that every code passes while no code is registered, and that only a registered code passes once one is. */
    @Test
    fun onlyRegisteredCodesPass() = runUnitTest {
        assertEquals(expected = RegisteredCodeCheck.PASSED, actual = check(registeredCodes = emptyList(), identifier = null))
        assertEquals(expected = RegisteredCodeCheck.PASSED, actual = check(registeredCodes = listOf(moving), identifier = moving.identifier))
        assertEquals(expected = RegisteredCodeCheck.UNREGISTERED, actual = check(registeredCodes = listOf(moving), identifier = "04COPY"))
        assertEquals(expected = RegisteredCodeCheck.UNREGISTERED, actual = check(registeredCodes = listOf(moving), identifier = null))
    }

    /** Verifies that a code that stays in a place passes within the radius of it, is out of place farther away and has an unknown location without a place to compare. */
    @Test
    fun placedCodePassesInPlace() = runUnitTest {
        val registeredCodes = listOf(placed, moving)
        assertEquals(expected = RegisteredCodeCheck.PASSED, actual = check(registeredCodes = registeredCodes, identifier = placed.identifier, latitude = 38.7227, longitude = -9.1393))
        assertEquals(expected = RegisteredCodeCheck.OUT_OF_PLACE, actual = check(registeredCodes = registeredCodes, identifier = placed.identifier, latitude = 38.7323, longitude = -9.1393))
        assertEquals(expected = RegisteredCodeCheck.LOCATION_UNKNOWN, actual = check(registeredCodes = registeredCodes, identifier = placed.identifier))
        assertEquals(expected = RegisteredCodeCheck.PASSED, actual = check(registeredCodes = registeredCodes, identifier = moving.identifier))
    }
}
