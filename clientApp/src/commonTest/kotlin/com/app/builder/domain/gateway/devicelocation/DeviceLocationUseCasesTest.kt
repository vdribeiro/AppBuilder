package com.app.builder.domain.gateway.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class DeviceLocationUseCasesTest: TestCase() {

    /** A device location of the admin user. */
    private val adminDeviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)

    /** The account of [FakeData.user], which owns [FakeData.deviceLocation], granted the given device location actions. */
    private fun ownerAccount(vararg actions: Pair<PermissionAction, PermissionScope>) =
        FakeData.account.copy(permissions = mapOf(PermissionType.DEVICE_LOCATION to actions.toMap()))

    /** Verifies that upserting a device location makes it observable both individually and in the device location list. */
    @Test
    fun crudDeviceLocation() = runUnitTest {
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .deviceLocationUseCases

        assertTrue(actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty().isEmpty())
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = adminDeviceLocation)
        assertEquals(expected = listOf(element = adminDeviceLocation), actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty())
        assertEquals(expected = adminDeviceLocation, actual = deviceLocationUseCases.observeDeviceLocation(uuid = adminDeviceLocation.uuid).firstOrNull())
    }

    /** Verifies that the device location list includes the deleted device locations. */
    @Test
    fun filterDeviceLocations() = runUnitTest {
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .deviceLocationUseCases
        val deletedDeviceLocation = adminDeviceLocation.copy(uuid = uuid(), deletedAt = now())

        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = adminDeviceLocation)
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deletedDeviceLocation)

        assertEquals(expected = setOf(adminDeviceLocation, deletedDeviceLocation), actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty().toSet())
    }

    /** Verifies that a user granted to read and create its own device locations creates its own device location, but can't change it, delete it or create one for another user. */
    @Test
    fun ownRowsCreate() = runUnitTest {
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = ownerAccount(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.MINE))
            .useCases
            .deviceLocationUseCases

        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation.copy(latitude = 0.0))
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation.copy(deletedAt = now()))
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid))

        assertEquals(expected = listOf(element = FakeData.deviceLocation), actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty())
    }

    /** Verifies that a user granted every device location action can't create a device location for another user. */
    @Test
    fun createForAnotherUserIsRefused() = runUnitTest {
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .deviceLocationUseCases

        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)

        assertTrue(actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty().isEmpty())
    }

    /** Verifies that a user granted to delete its own device locations deletes its own device location, and not the one of another user. */
    @Test
    fun ownRowsDelete() = runUnitTest {
        val deviceLocationDao = dependency.get().database.deviceLocationQueries
        listOf(FakeData.deviceLocation, adminDeviceLocation).forEach { deviceLocationDao.upsertDeviceLocation(DeviceLocation = it.toDeviceLocationSchema()) }
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = ownerAccount(PermissionAction.READ to PermissionScope.ALL, PermissionAction.DELETE to PermissionScope.MINE))
            .useCases
            .deviceLocationUseCases
        val deletedAt = now()

        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation.copy(deletedAt = deletedAt))
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = adminDeviceLocation.copy(deletedAt = deletedAt))

        assertEquals(expected = deletedAt, actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull()?.deletedAt)
        assertNull(actual = deviceLocationUseCases.observeDeviceLocation(uuid = adminDeviceLocation.uuid).firstOrNull()?.deletedAt)
    }

    /** Verifies that a user granted to delete its own device locations restores its own deleted device location, and not the one of another user. */
    @Test
    fun ownRowsRestore() = runUnitTest {
        val deviceLocationDao = dependency.get().database.deviceLocationQueries
        val deletedAt = now()
        listOf(FakeData.deviceLocation, adminDeviceLocation).forEach { deviceLocationDao.upsertDeviceLocation(DeviceLocation = it.copy(deletedAt = deletedAt).toDeviceLocationSchema()) }
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = ownerAccount(PermissionAction.READ to PermissionScope.ALL, PermissionAction.DELETE to PermissionScope.MINE))
            .useCases
            .deviceLocationUseCases

        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = adminDeviceLocation)

        assertNull(actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull()?.deletedAt)
        assertEquals(expected = deletedAt, actual = deviceLocationUseCases.observeDeviceLocation(uuid = adminDeviceLocation.uuid).firstOrNull()?.deletedAt)
    }

    /** Verifies that a user without any device location permission creates no device location and observes none. */
    @Test
    fun withoutPermission() = runUnitTest {
        val deviceLocationDao = dependency.get().database.deviceLocationQueries
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = FakeData.account)
            .useCases
            .deviceLocationUseCases

        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        assertTrue(actual = deviceLocationDao.getDeviceLocationUuids().awaitAsList().isEmpty())

        deviceLocationDao.upsertDeviceLocation(DeviceLocation = FakeData.deviceLocation.toDeviceLocationSchema())
        assertTrue(actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty().isEmpty())
        assertNull(actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())
    }
}
