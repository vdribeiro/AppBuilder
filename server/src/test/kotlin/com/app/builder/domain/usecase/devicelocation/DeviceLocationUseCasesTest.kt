package com.app.builder.domain.usecase.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.PushPayload
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class DeviceLocationUseCasesTest: TestCase() {

    /** Verifies that a device location fix can be upserted and retrieved, from the list and by UUID. */
    @Test
    fun crudDeviceLocations() = runServerTest {
        val deviceLocationUseCases = dependency.get()
            .useCases
            .deviceLocationUseCases
        val lastSyncUtc = now() - 1.days

        assertTrue(
            actual = deviceLocationUseCases.getDeviceLocations(
                userUuid = null,
                lastSyncUtc = lastSyncUtc,
                cursorUtc = null,
                cursorUuid = null,
                pageSize = ServerConfigs.value.pageSize
            ).successData().isEmpty()
        )
        assertEquals(expected = Outcome.NotFound, actual = deviceLocationUseCases.getDeviceLocation(uuid = FakeData.deviceLocation.uuid))
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation))
        assertEquals(
            expected = listOf(FakeData.deviceLocation),
            actual = deviceLocationUseCases.getDeviceLocations(
                userUuid = null,
                lastSyncUtc = lastSyncUtc,
                cursorUtc = null,
                cursorUuid = null,
                pageSize = ServerConfigs.value.pageSize
            ).successData().unstamped()
        )
        assertEquals(expected = FakeData.deviceLocation, actual = deviceLocationUseCases.getDeviceLocation(uuid = FakeData.deviceLocation.uuid).successData().unstamped())
    }

    /** Verifies that upserting a device location triggers a notification for its user and for the users with a device location permission, but for no other user. */
    @Test
    fun upsertNotifiesTheUsersThatCanRead() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        val deviceLocationUseCases = dependency.get()
            .useCases
            .deviceLocationUseCases
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases
        val other = seedUser(registrationForm = FakeData.registrationForm(username = "other_device_location_user", permissions = mapOf(PermissionType.USER to Permission.READ)))

        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation))

        // FakeData.user owns the device location without any device location permission, and the admin can write every entity type.
        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.user.uuid).firstOrNull().orEmpty().any { it is PushPayload.EntityNotification && it.entityType == EntityType.DEVICE_LOCATION })
        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).firstOrNull().orEmpty().any { it is PushPayload.EntityNotification && it.entityType == EntityType.DEVICE_LOCATION })
        assertFalse(actual = notificationsUseCases.observeNotifications(userUuid = other.user.uuid).firstOrNull().orEmpty().any { it is PushPayload.EntityNotification && it.entityType == EntityType.DEVICE_LOCATION })
    }

    /** Verifies that fetching device locations filters by the time the server stored them, however old their modification time, and paginates using the receivedAt/UUID cursor. */
    @Test
    fun getDeviceLocationsSinceLastSyncAndPaginated() = runServerTest {
        val deviceLocationUseCases = dependency.get()
            .useCases
            .deviceLocationUseCases

        val old = FakeData.deviceLocation.copy(uuid = uuid(), modifiedAt = now())
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceLocationUseCases.upsertDeviceLocation(deviceLocation = old))
        it.scheduler.advanceTimeBy(delayTime = 10.minutes)
        val now = now()
        val recent = FakeData.deviceLocation.copy(uuid = uuid(), modifiedAt = now - 1.days)
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceLocationUseCases.upsertDeviceLocation(deviceLocation = recent))

        assertEquals(
            expected = listOf(recent),
            actual = deviceLocationUseCases.getDeviceLocations(userUuid = null, lastSyncUtc = now - 1.minutes, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped()
        )
        assertTrue(
            actual = deviceLocationUseCases.getDeviceLocations(userUuid = null, lastSyncUtc = now + 1.minutes, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty()
        )

        val firstPage = deviceLocationUseCases.getDeviceLocations(
            userUuid = null,
            lastSyncUtc = Instant.UNIX_EPOCH,
            cursorUtc = null,
            cursorUuid = null,
            pageSize = 1
        ).successData()
        assertEquals(expected = listOf(recent), actual = firstPage.unstamped())

        val secondPage = deviceLocationUseCases.getDeviceLocations(
            userUuid = null,
            lastSyncUtc = Instant.UNIX_EPOCH,
            cursorUtc = firstPage.last().receivedAt,
            cursorUuid = firstPage.last().uuid,
            pageSize = 1
        ).successData()
        assertEquals(expected = listOf(old), actual = secondPage.unstamped())
    }

    /** Verifies that fetching the device locations of a user leaves out the ones of every other user. */
    @Test
    fun getDeviceLocationsOfUser() = runServerTest {
        val deviceLocationUseCases = dependency.get()
            .useCases
            .deviceLocationUseCases
        val adminDeviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)

        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation))
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceLocationUseCases.upsertDeviceLocation(deviceLocation = adminDeviceLocation))
        assertEquals(
            expected = listOf(adminDeviceLocation),
            actual = deviceLocationUseCases.getDeviceLocations(
                userUuid = FakeData.adminUser.uuid,
                lastSyncUtc = now() - 1.days,
                cursorUtc = null,
                cursorUuid = null,
                pageSize = ServerConfigs.value.pageSize
            ).successData().unstamped()
        )
    }

    /** Verifies that when the database fails, its reads and write report [Outcome.Error] rather than an empty list, a missing fix or a refused write. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val deviceLocationUseCases = dependency.get()
            .useCases
            .deviceLocationUseCases
        database.get().reset()

        listOf(
            "getDeviceLocations" to deviceLocationUseCases.getDeviceLocations(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize),
            "getDeviceLocation" to deviceLocationUseCases.getDeviceLocation(uuid = FakeData.deviceLocation.uuid),
            "upsertDeviceLocation" to deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }
}
