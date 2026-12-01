package com.app.builder.ui.navigation.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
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
    private fun store(useCases: UseCases, deviceLocationUuid: String = stored.uuid.toString()): DeviceLocationDetailScreenStore = DeviceLocationDetailScreenStore(
        state = DeviceLocationDetailScreenState(),
        router = router,
        deviceLocationUseCases = useCases.deviceLocationUseCases,
        userUseCases = useCases.userUseCases,
        authenticationUseCases = useCases.authenticationUseCases,
        deviceLocationUuid = deviceLocationUuid
    )

    /** Verifies that the store shows the stored device location, its coordinates as typed text and the name of its user. */
    @Test
    fun showsTheStoredDeviceLocation() = runUnitTest {
        val state = store(useCases = storedDeviceLocationUseCases()).stateFlow.first { it.deviceLocation != null && it.userNames.isNotEmpty() }

        assertEquals(expected = stored, actual = state.deviceLocation)
        assertEquals(expected = stored.latitude.toString() to stored.longitude.toString(), actual = state.latitude to state.longitude)
        assertEquals(expected = FakeData.adminUser.name, actual = state.userNames[stored.userUuid])
        assertFalse(actual = state.editing)
    }

    /** Verifies that the store shows no device location for an invalid uuid. */
    @Test
    fun invalidUuidShowsNothing() = runUnitTest {
        val store = store(useCases = storedDeviceLocationUseCases(), deviceLocationUuid = "not-a-uuid")
        testScheduler.advanceUntilIdle()

        assertNull(actual = store.state.deviceLocation)
    }

    /** Verifies that the edited user, device time and coordinates are stored once saved. */
    @Test
    fun savesTheEdits() = runUnitTest {
        val useCases = storedDeviceLocationUseCases()
        val deviceTime = Instant.parse(input = "2021-06-01T18:00:00Z")
        val store = store(useCases = useCases)
        store.stateFlow.first { it.deviceLocation != null }

        store.send(action = DeviceLocationDetailScreenAction.Edit)
        store.send(action = DeviceLocationDetailScreenAction.ChangeUser(userUuid = FakeData.user.uuid))
        store.send(action = DeviceLocationDetailScreenAction.ChangeDeviceTime(deviceTime = deviceTime))
        store.send(action = DeviceLocationDetailScreenAction.ChangeLatitude(latitude = "10.5"))
        store.send(action = DeviceLocationDetailScreenAction.ChangeLongitude(longitude = "-20.25"))
        assertTrue(actual = store.stateFlow.first { it.longitude == "-20.25" }.editing)
        store.send(action = DeviceLocationDetailScreenAction.Save)
        store.stateFlow.first { !it.editing }

        val saved = assertNotNull(actual = useCases.deviceLocationUseCases.observeDeviceLocation(uuid = stored.uuid).first { it?.userUuid == FakeData.user.uuid })
        assertEquals(expected = deviceTime, actual = saved.deviceTime)
        assertEquals(expected = 10.5 to -20.25, actual = saved.latitude to saved.longitude)
    }

    /** Verifies that an invalid coordinate is flagged and keeps the device location from being saved. */
    @Test
    fun invalidCoordinateIsNotSaved() = runUnitTest {
        val useCases = storedDeviceLocationUseCases()
        val store = store(useCases = useCases)
        store.stateFlow.first { it.deviceLocation != null }

        store.send(action = DeviceLocationDetailScreenAction.Edit)
        store.send(action = DeviceLocationDetailScreenAction.ChangeLatitude(latitude = "91"))
        val state = store.stateFlow.first { it.latitude == "91" }
        assertTrue(actual = state.latitudeError)
        assertFalse(actual = state.longitudeError)
        store.send(action = DeviceLocationDetailScreenAction.Save)
        testScheduler.advanceUntilIdle()

        assertTrue(actual = store.state.editing)
        assertEquals(expected = stored.latitude, actual = useCases.deviceLocationUseCases.observeDeviceLocation(uuid = stored.uuid).first()?.latitude)
    }

    /** Verifies that cancelling an edit restores the stored coordinates and stops editing. */
    @Test
    fun cancelDiscardsTheEdits() = runUnitTest {
        val store = store(useCases = storedDeviceLocationUseCases())
        store.stateFlow.first { it.deviceLocation != null }

        store.send(action = DeviceLocationDetailScreenAction.Edit)
        store.send(action = DeviceLocationDetailScreenAction.ChangeLatitude(latitude = "10.5"))
        assertTrue(actual = store.stateFlow.first { it.latitude == "10.5" }.editing)
        store.send(action = DeviceLocationDetailScreenAction.Cancel)

        val state = store.stateFlow.first { !it.editing }
        assertEquals(expected = stored.latitude.toString(), actual = state.latitude)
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
