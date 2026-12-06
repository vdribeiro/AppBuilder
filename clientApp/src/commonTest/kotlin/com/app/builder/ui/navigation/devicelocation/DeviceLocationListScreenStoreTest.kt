package com.app.builder.ui.navigation.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.DeviceLocation.Property
import com.app.builder.domain.gateway.UseCases
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

class DeviceLocationListScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** A device location of the admin user, in 2020. */
    private val early = FakeData.deviceLocation.copy(
        uuid = uuid(),
        userUuid = FakeData.adminUser.uuid,
        deviceTime = Instant.parse(input = "2020-01-01T09:00:00Z"),
    )

    /** A device location of the admin user, in 2021. */
    private val late = FakeData.deviceLocation.copy(
        uuid = uuid(),
        userUuid = FakeData.adminUser.uuid,
        provider = "network",
        deviceTime = Instant.parse(input = "2021-06-01T18:00:00Z"),
    )

    /** A deleted device location of the admin user, which the list only shows on request. */
    private val deleted = FakeData.deviceLocation.copy(
        uuid = uuid(),
        userUuid = FakeData.adminUser.uuid,
        deviceTime = Instant.parse(input = "2019-01-01T09:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
    )

    /** Every [Property] name, so every property is searchable and visible unless a test narrows it. */
    private val allProperties = Property.entries.map { it.name }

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
     * @param useCases The use cases the store reads with.
     * @param lastKnownLocation The last known location of this device, or `null` when there is none.
     * @return The device location list store.
     */
    private fun store(useCases: UseCases, lastKnownLocation: DeviceLocationFix? = null): DeviceLocationListScreenStore = store {
        DeviceLocationListScreenStore(
            state = DeviceLocationListScreenState(),
            router = router,
            deviceLocationUseCases = useCases.deviceLocationUseCases,
            userUseCases = useCases.userUseCases,
            authenticationUseCases = useCases.authenticationUseCases,
            lastKnownLocation = { lastKnownLocation }
        )
    }

    /** Verifies that the list sorts by device time, hides the deleted device locations and shows the user name and provider of each device location. */
    @Test
    fun listsDeviceLocationsNewestFirst() = runUnitTest {
        val useCases = loggedInUseCases()
        listOf(early, late, deleted).forEach { useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = it) }
        AppFile.DeviceLocationPreferences.save {
            AppFile.ActionBarData(sortProperty = Property.DEVICE_TIME.name, sortAscending = false, searchableProperties = allProperties, visibleProperties = allProperties)
        }

        val items = store(useCases = useCases).stateFlow.first { state -> state.deviceLocations.size == 2 && state.deviceLocations.all { it.userName != null } }.deviceLocations

        assertEquals(expected = listOf(late.uuid.toString(), early.uuid.toString()), actual = items.map { it.uuid })
        assertEquals(expected = listOf(FakeData.adminUser.name, FakeData.adminUser.name), actual = items.map { it.userName })
        assertEquals(expected = listOf(late.userUuid.toString(), early.userUuid.toString()), actual = items.map { it.userUuid })
        assertEquals(expected = listOf("network", "gps"), actual = items.map { it.provider })
    }

    /** Verifies that the list keeps only the device locations matching the search. */
    @Test
    fun searchesDeviceLocations() = runUnitTest {
        val useCases = loggedInUseCases()
        listOf(early, late).forEach { useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = it) }
        AppFile.DeviceLocationPreferences.save {
            AppFile.ActionBarData(search = "network", sortProperty = Property.DEVICE_TIME.name, searchableProperties = listOf(Property.PROVIDER.name), visibleProperties = allProperties)
        }

        val items = store(useCases = useCases).stateFlow.first { it.deviceLocations.size == 1 }.deviceLocations

        assertEquals(expected = listOf(late.uuid.toString()), actual = items.map { it.uuid })
    }

    /** Verifies that the list hides the properties that are not visible. */
    @Test
    fun hidesInvisibleProperties() = runUnitTest {
        val useCases = loggedInUseCases()
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = early)
        AppFile.DeviceLocationPreferences.save {
            AppFile.ActionBarData(sortProperty = Property.DEVICE_TIME.name, searchableProperties = allProperties, visibleProperties = listOf(Property.DEVICE_TIME.name))
        }

        val item = store(useCases = useCases).stateFlow.first { it.deviceLocations.size == 1 }.deviceLocations.single()

        assertEquals(expected = early.deviceTime.toString(), actual = item.deviceTime)
        assertNull(actual = item.userUuid)
        assertNull(actual = item.userName)
        assertNull(actual = item.provider)
        assertNull(actual = item.latitude)
        assertNull(actual = item.accuracy)
    }

    /** Verifies that selecting a device location navigates to its detail screen. */
    @Test
    fun selectNavigatesToTheDetailScreen() = runUnitTest {
        val useCases = loggedInUseCases()
        val store = store(useCases = useCases)

        store.send(action = DeviceLocationListScreenAction.SelectDeviceLocation(deviceLocationUuid = early.uuid.toString()))

        store.stateFlow.first { router.backStack.isNotEmpty() }
        assertEquals(expected = listOf<Any>(Screen.DeviceLocationDetail(uuid = early.uuid.toString())), actual = router.backStack.toList())
    }

    /** Verifies that recording a device location stores the last known location of this device for the current user. */
    @Test
    fun recordDeviceLocationStoresTheFixForTheCurrentUser() = runUnitTest {
        val useCases = loggedInUseCases()
        val fix = DeviceLocationFix(
            uuid = uuid(),
            provider = "gps",
            fixTime = 1_600_000_000_000,
            deviceTime = 1_600_000_001_000,
            latitude = 38.7223,
            longitude = -9.1393,
            altitude = null,
            accuracy = 5.0,
            bearing = null,
            speed = null,
        )

        val store = store(useCases = useCases, lastKnownLocation = fix)
        store.stateFlow.first { it.userUuid != null }

        store.send(action = DeviceLocationListScreenAction.RecordDeviceLocation)

        val recorded = useCases.deviceLocationUseCases.observeDeviceLocations().first { it.isNotEmpty() }.single()
        assertEquals(expected = fix.uuid to FakeData.adminUser.uuid, actual = recorded.uuid to recorded.userUuid)
    }

    /** Verifies that recording a device location without a last known location stores nothing and shows a message, which is dismissed on request. */
    @Test
    fun recordDeviceLocationWithoutALocationShowsAMessage() = runUnitTest {
        val useCases = loggedInUseCases()
        val store = store(useCases = useCases)
        store.stateFlow.first { it.userUuid != null }

        store.send(action = DeviceLocationListScreenAction.RecordDeviceLocation)
        assertEquals(expected = "device_location_unavailable", actual = store.stateFlow.first { it.message != null }.message)
        assertEquals(expected = emptyList(), actual = useCases.deviceLocationUseCases.observeDeviceLocations().first())

        store.send(action = DeviceLocationListScreenAction.DismissMessage)
        store.stateFlow.first { it.message == null }
    }

    /** Verifies that a denied location permission shows a message. */
    @Test
    fun locationPermissionDeniedShowsAMessage() = runUnitTest {
        val store = store(useCases = loggedInUseCases())

        store.send(action = DeviceLocationListScreenAction.LocationPermissionDenied)

        assertEquals(expected = "device_location_permission_denied", actual = store.stateFlow.first { it.message != null }.message)
    }

    /** Verifies that the device location of the detail screen in the back stack is reported as the selected device location. */
    @Test
    fun selectedDeviceLocationIsReported() = runUnitTest {
        val useCases = loggedInUseCases()
        router.navigate(screen = Screen.DeviceLocationList)
        router.navigate(screen = Screen.DeviceLocationDetail(uuid = early.uuid.toString()))

        val state = store(useCases = useCases).stateFlow.first { it.selectedDeviceLocationUuid != null }

        assertEquals(expected = early.uuid.toString(), actual = state.selectedDeviceLocationUuid)
    }

    /** Verifies that recording a device location reports the stored fix as the selected device location. */
    @Test
    fun recordDeviceLocationSelectsTheStoredFix() = runUnitTest {
        val useCases = loggedInUseCases()
        val fix = DeviceLocationFix(
            uuid = uuid(),
            provider = "gps",
            fixTime = 1_600_000_000_000,
            deviceTime = 1_600_000_001_000,
            latitude = 38.7223,
            longitude = -9.1393,
            altitude = null,
            accuracy = 5.0,
            bearing = null,
            speed = null,
        )

        val store = store(useCases = useCases, lastKnownLocation = fix)
        store.stateFlow.first { it.userUuid != null }

        store.send(action = DeviceLocationListScreenAction.RecordDeviceLocation)

        val state = store.stateFlow.first { it.selectedDeviceLocationUuid != null }
        assertEquals(expected = fix.uuid.toString(), actual = state.selectedDeviceLocationUuid)
    }
}
