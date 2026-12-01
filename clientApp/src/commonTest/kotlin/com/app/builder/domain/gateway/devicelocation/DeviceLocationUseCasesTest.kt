package com.app.builder.domain.gateway.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class DeviceLocationUseCasesTest: TestCase() {

    /** Verifies that upserting a device location makes it observable both individually and in the device location list. */
    @Test
    fun crudDeviceLocation() = runUnitTest {
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .deviceLocationUseCases

        assertTrue(actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty().isEmpty())
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        assertEquals(expected = listOf(element = FakeData.deviceLocation), actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.deviceLocation, actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())
    }

    /** Verifies that the device location list includes the deleted device locations. */
    @Test
    fun filterDeviceLocations() = runUnitTest {
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .deviceLocationUseCases
        val deletedDeviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), deletedAt = now())

        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deletedDeviceLocation)

        assertEquals(expected = setOf(FakeData.deviceLocation, deletedDeviceLocation), actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty().toSet())
    }

    /** Verifies that a user without any device location permission creates its own device location, but can't change it, delete it or create one for another user. */
    @Test
    fun withoutWritePermission() = runUnitTest {
        // FakeData.account has no device location permission, and owns FakeData.deviceLocation.
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = FakeData.account)
            .useCases
            .deviceLocationUseCases

        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation.copy(latitude = 0.0))
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation.copy(deletedAt = now()))
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid))

        assertEquals(expected = listOf(element = FakeData.deviceLocation), actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty())
    }
}
