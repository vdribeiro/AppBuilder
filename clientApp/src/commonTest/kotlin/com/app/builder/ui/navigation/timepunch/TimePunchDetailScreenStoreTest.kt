package com.app.builder.ui.navigation.timepunch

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
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class TimePunchDetailScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** A stored time punch of the admin user. */
    private val stored = TimePunch(
        userUuid = FakeData.adminUser.uuid,
        time = Instant.parse(input = "2020-01-01T09:00:00Z"),
    )

    /**
     * Logs the admin user in.
     *
     * @return The use cases of the admin user.
     */
    private suspend fun loggedInUseCases(): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        return useCases
    }

    /**
     * Creates the store of the given [useCases].
     *
     * @param useCases The use cases the store reads and writes with.
     * @param timePunchUuid UUID of the time punch the store shows.
     * @param new Whether the time punch is new.
     * @return The time punch detail store.
     */
    private fun store(useCases: UseCases, timePunchUuid: String, new: Boolean = false): TimePunchDetailScreenStore = store {
        TimePunchDetailScreenStore(
            state = TimePunchDetailScreenState(),
            router = router,
            timePunchUseCases = useCases.timePunchUseCases,
            userUseCases = useCases.userUseCases,
            deviceLocationUseCases = useCases.deviceLocationUseCases,
            authenticationUseCases = useCases.authenticationUseCases,
            timePunchUuid = timePunchUuid,
            new = new
        )
    }

    /** Verifies that the store shows the stored time punch and the name of its user. */
    @Test
    fun showsTheStoredTimePunch() = runUnitTest {
        val useCases = loggedInUseCases()
        useCases.timePunchUseCases.upsertTimePunch(timePunch = stored)

        val state = store(useCases = useCases, timePunchUuid = stored.uuid.toString()).stateFlow.first { it.item?.userName != null }

        assertEquals(expected = stored.uuid, actual = state.item?.timePunch?.uuid)
        assertEquals(expected = FakeData.adminUser.name, actual = state.item?.userName)
        assertFalse(actual = state.editing)
    }

    /** Verifies that the store shows the coordinates of the device location recorded with the stored time punch, and opens its detail screen. */
    @Test
    fun opensTheRecordedDeviceLocation() = runUnitTest {
        val useCases = loggedInUseCases()
        val deviceLocation = FakeData.deviceLocation.copy(userUuid = FakeData.adminUser.uuid)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deviceLocation)
        val timePunch = stored.copy(deviceLocationUuid = deviceLocation.uuid)
        useCases.timePunchUseCases.upsertTimePunch(timePunch = timePunch)
        val store = store(useCases = useCases, timePunchUuid = timePunch.uuid.toString())

        val state = store.stateFlow.first { it.deviceLocation != null && it.item != null }
        store.send(action = TimePunchDetailScreenAction.OpenDeviceLocation)

        assertEquals(expected = deviceLocation.uuid, actual = state.deviceLocation?.uuid)
        assertEquals(expected = "${deviceLocation.latitude}, ${deviceLocation.longitude}", actual = state.item?.location)
        assertEquals(expected = Screen.DeviceLocationDetail(uuid = deviceLocation.uuid.toString()), actual = router.backStack.lastOrNull())
    }

    /** Verifies that a time punch whose device location is not on this device shows the UUID of the device location and has no device location to open. */
    @Test
    fun missingDeviceLocationCannotBeOpened() = runUnitTest {
        val useCases = loggedInUseCases()
        val timePunch = stored.copy(deviceLocationUuid = uuid())
        useCases.timePunchUseCases.upsertTimePunch(timePunch = timePunch)
        val store = store(useCases = useCases, timePunchUuid = timePunch.uuid.toString())

        val state = store.stateFlow.first { it.item != null }
        store.send(action = TimePunchDetailScreenAction.OpenDeviceLocation)

        assertNull(actual = state.deviceLocation)
        assertEquals(expected = timePunch.deviceLocationUuid.toString(), actual = state.item?.location)
        assertNull(actual = router.backStack.lastOrNull())
    }

    /** Verifies that a new time punch starts in edit mode for the current user, and is stored for the picked user at the changed time once saved. */
    @Test
    fun savesANewTimePunchForAnotherUser() = runUnitTest {
        val useCases = loggedInUseCases()
        val uuid = uuid()
        val time = Instant.parse(input = "2021-06-01T18:00:00Z")
        val store = store(useCases = useCases, timePunchUuid = uuid.toString(), new = true)

        val started = store.stateFlow.first { it.item != null }
        assertTrue(actual = started.editing && started.new)
        assertEquals(expected = FakeData.adminUser.uuid, actual = started.item?.timePunch?.userUuid)

        store.send(action = TimePunchDetailScreenAction.ChangeUser(userUuid = FakeData.user.uuid))
        store.send(action = TimePunchDetailScreenAction.ChangeTime(time = time))
        store.send(action = TimePunchDetailScreenAction.Save)

        val saved = assertNotNull(actual = useCases.timePunchUseCases.observeTimePunch(uuid = uuid).first { it != null })
        assertEquals(expected = FakeData.user.uuid, actual = saved.userUuid)
        assertEquals(expected = time, actual = saved.time)
        assertEquals(expected = TimePunch.Source.MANUAL, actual = saved.source)
        assertFalse(actual = store.stateFlow.first { !it.editing }.new)
    }

    /** Verifies that cancelling an edit restores the stored time and stops editing. */
    @Test
    fun cancelDiscardsTheEdits() = runUnitTest {
        val useCases = loggedInUseCases()
        useCases.timePunchUseCases.upsertTimePunch(timePunch = stored)
        val store = store(useCases = useCases, timePunchUuid = stored.uuid.toString())
        store.stateFlow.first { it.item != null }

        store.send(action = TimePunchDetailScreenAction.Edit)
        store.send(action = TimePunchDetailScreenAction.ChangeTime(time = Instant.parse(input = "2022-01-01T00:00:00Z")))
        assertTrue(actual = store.stateFlow.first { it.item?.timePunch?.time != stored.time }.editing)
        store.send(action = TimePunchDetailScreenAction.Cancel)

        val state = store.stateFlow.first { !it.editing }
        assertEquals(expected = stored.time, actual = state.item?.timePunch?.time)
    }
}
