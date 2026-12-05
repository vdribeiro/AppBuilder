package com.app.builder.ui.navigation.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.domain.gateway.UseCases
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class DeviceLocationDetailScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** A stored device location of the admin user. */
    private val stored = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)

    /**
     * Logs the admin user in and stores [stored].
     *
     * @return The use cases of the admin user.
     */
    private suspend fun storedDeviceLocationUseCases(): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = stored)
        return useCases
    }

    /**
     * Creates the store of the given [useCases].
     *
     * @param useCases The use cases the store reads and writes with.
     * @param deviceLocationUuid UUID of the device location the store shows.
     * @return The device location detail store.
     */
    private fun store(useCases: UseCases, deviceLocationUuid: String = stored.uuid.toString()): DeviceLocationDetailScreenStore = store {
        DeviceLocationDetailScreenStore(
            state = DeviceLocationDetailScreenState(),
            router = router,
            deviceLocationUseCases = useCases.deviceLocationUseCases,
            userUseCases = useCases.userUseCases,
            authenticationUseCases = useCases.authenticationUseCases,
            deviceLocationUuid = deviceLocationUuid
        )
    }

    /** Verifies that the store shows the stored device location and the name of its user. */
    @Test
    fun showsTheStoredDeviceLocation() = runUnitTest {
        val state = store(useCases = storedDeviceLocationUseCases()).stateFlow.first { it.deviceLocation != null && it.userNames.isNotEmpty() }

        assertEquals(expected = stored, actual = state.deviceLocation)
        assertEquals(expected = FakeData.adminUser.name, actual = state.userNames[stored.userUuid])
    }

    /** Verifies that the store shows no device location for an invalid UUID. */
    @Test
    fun invalidUuidShowsNothing() = runUnitTest {
        val store = store(useCases = storedDeviceLocationUseCases(), deviceLocationUuid = "not-a-uuid")
        testScheduler.advanceUntilIdle()

        assertNull(actual = store.state.deviceLocation)
    }

    /** Verifies that deleting sets the deletion time and leaves the screen, and that restoring clears it. */
    @Test
    fun deletesAndRestores() = runUnitTest {
        val useCases = storedDeviceLocationUseCases()
        val store = store(useCases = useCases)
        store.stateFlow.first { it.deviceLocation != null }

        store.send(action = DeviceLocationDetailScreenAction.Delete)
        assertNotNull(actual = useCases.deviceLocationUseCases.observeDeviceLocation(uuid = stored.uuid).first { it?.deletedAt != null })
        store.stateFlow.first { it.deviceLocation?.deletedAt != null }

        store.send(action = DeviceLocationDetailScreenAction.Restore)
        assertNotNull(actual = useCases.deviceLocationUseCases.observeDeviceLocation(uuid = stored.uuid).first { it != null && it.deletedAt == null })
    }
}
