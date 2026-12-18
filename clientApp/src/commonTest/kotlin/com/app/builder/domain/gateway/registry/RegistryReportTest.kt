package com.app.builder.domain.gateway.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.registry.Registry
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RegistryReportTest: TestCase() {

    /** The start of the reported range. */
    private val from = Instant.parse(input = "2020-01-01T00:00:00Z")

    /** The end of the reported range. */
    private val to = Instant.parse(input = "2020-01-08T00:00:00Z")

    /** The user the reports are for. */
    private val userUuid = FakeData.adminUser.uuid

    /**
     * Builds a registry of a request of [userUuid] made an hour times [hour] into the range.
     *
     * @param hour The hours between the start of the range and the request.
     * @param payload The payload of the request.
     * @param entityType The type of the entity of the request.
     * @return The registry.
     */
    private fun registry(hour: Int, payload: String?, entityType: EntityType = EntityType.ACCOUNT): Registry = FakeData.registry.copy(
        requestUuid = uuid(),
        requestUtc = from + hour.hours,
        requestSentUtc = from + hour.hours,
        userUuid = userUuid,
        entityUuid = userUuid,
        entityType = entityType,
        payload = payload
    )

    /** Verifies that the activity is, newest first, the requests of the user and the security events of its account in the range, also when another user caused them, with the first registry of each device as a new device. */
    @Test
    fun activity() = runUnitTest {
        val otherDevice = uuid()
        val saved = registry(hour = 6, payload = encode(value = FakeData.task), entityType = EntityType.TASK)
        val reset = registry(hour = 3, payload = "reset_pin").copy(userUuid = uuid())
        val registries = listOf(
            registry(hour = 1, payload = "login"),
            registry(hour = 2, payload = "tag_login_out_of_place"),
            reset,
            registry(hour = 4, payload = "login").copy(deviceUuid = otherDevice),
            registry(hour = 5, payload = "login").copy(entityUuid = uuid(), userUuid = uuid(), deviceUuid = uuid()),
            saved,
            registry(hour = 7, payload = encode(value = FakeData.task), entityType = EntityType.TASK).copy(userUuid = uuid()),
            registry(hour = -1, payload = "login").copy(deviceUuid = uuid()),
        )

        val activity = registries.toActivity(userUuid = userUuid, from = from, to = to)

        assertEquals(
            expected = listOf(null, SecurityEvent.PASSWORD_LOGIN, SecurityEvent.NEW_DEVICE, SecurityEvent.PIN_RESET, SecurityEvent.TAG_LOGIN_OUT_OF_PLACE, SecurityEvent.PASSWORD_LOGIN, SecurityEvent.NEW_DEVICE),
            actual = activity.map { it.event }
        )
        assertEquals(expected = activity.sortedByDescending { it.registry.requestUtc }, actual = activity)
        assertEquals(expected = saved.requestUuid, actual = activity.first().registry.requestUuid)
        assertTrue(actual = activity.any { it.registry.requestUuid == reset.requestUuid })
        assertEquals(expected = setOf(otherDevice, FakeData.registry.deviceUuid), actual = activity.filter { it.event == SecurityEvent.NEW_DEVICE }.map { it.registry.deviceUuid }.toSet())
        assertTrue(actual = SecurityEvent.TAG_LOGIN_OUT_OF_PLACE.tagWarning && SecurityEvent.TAG_LOGIN_LOCATION_UNKNOWN.tagWarning)
        assertFalse(actual = SecurityEvent.PASSWORD_LOGIN.tagWarning)
    }
}
