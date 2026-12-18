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

class RegistryActivityTest: TestCase() {

    /** The start of the reported range. */
    private val from = Instant.parse(input = "2020-01-01T00:00:00Z")

    /** The end of the reported range. */
    private val to = Instant.parse(input = "2020-01-08T00:00:00Z")

    /** The user the activity is of. */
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

    /** Verifies that the activity is, newest first, the registries of the requests of the user and of the events of its account in the range, also when another user caused them. */
    @Test
    fun activity() = runUnitTest {
        val saved = registry(hour = 6, payload = encode(value = FakeData.task), entityType = EntityType.TASK)
        val reset = registry(hour = 3, payload = "reset_pin").copy(userUuid = uuid())
        val warned = registry(hour = 2, payload = "tag_login_out_of_place")
        val login = registry(hour = 1, payload = "login")
        val registries = listOf(
            login,
            warned,
            reset,
            registry(hour = 5, payload = "login").copy(entityUuid = uuid(), userUuid = uuid()),
            saved,
            registry(hour = 7, payload = encode(value = FakeData.task), entityType = EntityType.TASK).copy(userUuid = uuid()),
            registry(hour = -1, payload = "login"),
        )

        val activity = registries.map { RegistryEntry(registry = it, userName = null) }.toActivity(userUuid = userUuid, from = from, to = to).map { it.registry }

        assertEquals(expected = listOf(saved, reset, warned, login), actual = activity)
        assertEquals(expected = listOf(null, AccountEvent.PIN_RESET, AccountEvent.TAG_LOGIN_OUT_OF_PLACE, AccountEvent.PASSWORD_LOGIN), actual = activity.map { it.accountEvent })
        assertTrue(actual = AccountEvent.TAG_LOGIN_OUT_OF_PLACE.tagWarning && AccountEvent.TAG_LOGIN_LOCATION_UNKNOWN.tagWarning)
        assertFalse(actual = AccountEvent.PASSWORD_LOGIN.tagWarning)
        assertEquals(expected = setOf(AccountEvent.PASSWORD_LOGIN, AccountEvent.TAG_LOGIN, AccountEvent.TAG_LOGIN_OUT_OF_PLACE, AccountEvent.TAG_LOGIN_LOCATION_UNKNOWN), actual = AccountEvent.entries.filter { it.login }.toSet())
    }

    /** Verifies that a registry tells an account event only when it is the registry of an account with the payload of the event. */
    @Test
    fun accountEvent() = runUnitTest {
        assertEquals(expected = AccountEvent.LOGOUT, actual = registry(hour = 1, payload = "logout").accountEvent)
        assertEquals(expected = null, actual = registry(hour = 1, payload = "logout", entityType = EntityType.TASK).accountEvent)
        assertEquals(expected = null, actual = registry(hour = 1, payload = encode(value = FakeData.adminAccount)).accountEvent)
    }

    /** Verifies that the new device requests are the earliest registry of the user for each of its devices. */
    @Test
    fun newDeviceRequests() = runUnitTest {
        val otherDevice = uuid()
        val first = registry(hour = 1, payload = "login")
        val firstOfOther = registry(hour = 3, payload = "login").copy(deviceUuid = otherDevice)
        val registries = listOf(
            registry(hour = 2, payload = "login"),
            first,
            registry(hour = 4, payload = "login").copy(deviceUuid = otherDevice),
            firstOfOther,
            registry(hour = 0, payload = "login").copy(userUuid = uuid(), deviceUuid = uuid()),
        )

        assertEquals(expected = setOf(first.requestUuid, firstOfOther.requestUuid), actual = registries.map { RegistryEntry(registry = it, userName = null) }.toNewDeviceRequests(userUuid = userUuid))
    }
}
