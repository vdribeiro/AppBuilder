package com.app.builder.ui.navigation.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.devicelocation.DeviceLocationProvider
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.devicelocation.toDeviceLocationSchema
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.count
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.devicelocation.LocalDeviceLocationProvider
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.permission.LocalPermissionManager
import com.app.builder.ui.permission.Permission
import com.app.builder.ui.permission.PermissionManager
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

/** A location provider that reports itself available, without reaching any platform location API. */
private class AvailableDeviceLocationProvider: DeviceLocationProvider() {
    override val available: Boolean = true
}

/** Grants every permission without reaching any platform permission API. */
private class GrantingPermissionManager: PermissionManager() {
    override suspend fun hasPermission(permission: Permission): Boolean = true
}

class DeviceLocationListScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, deviceLocations = true, timePunches = true, tasks = true, buildings = true, equipments = true, materials = true) }
    }

    /**
     * Renders the device location list screen with its filters store, which seeds the preferences the list store waits for, as the device location entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @param deviceLocationProvider The location provider the screen reads.
     * @param permissionManager The permission manager the screen asks for the location permission.
     * @param lastKnownLocation The last known location the store records.
     * @return The [DeviceLocationListScreenStore] and the [SessionStore] rendered.
     */
    private fun ComposeUiTest.setDeviceLocationListScreen(
        useCases: UseCases,
        deviceLocationProvider: DeviceLocationProvider = DeviceLocationProvider(),
        permissionManager: PermissionManager = PermissionManager(),
        lastKnownLocation: DeviceLocationFix? = null,
    ): Pair<DeviceLocationListScreenStore, SessionStore> {
        val properties = DeviceLocation.Property.entries.map { it.name }.toPersistentList()
        val defaults = ActionBarFile.Data(
            search = "",
            sortProperty = DeviceLocation.Property.DEVICE_TIME.name,
            sortAscending = false,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store {
            FiltersStore(
                state = FiltersState(visibleProperties = properties, searchableProperties = properties),
                actionBarFile = AppFile.deviceLocationPreferences,
                defaults = defaults
            )
        }
        val store = store {
            DeviceLocationListScreenStore(
                state = DeviceLocationListScreenState(),
                router = router,
                deviceLocationUseCases = useCases.deviceLocationUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                lastKnownLocation = { lastKnownLocation }
            )
        }

        setUI {
            CompositionLocalProvider(
                LocalDeviceLocationProvider provides deviceLocationProvider,
                LocalPermissionManager provides permissionManager,
            ) {
                DeviceLocationListScreen(
                    sessionStore = sessionStore,
                    filtersStore = filtersStore,
                    store = store
                )
            }
        }

        return store to sessionStore
    }

    /**
     * Stores a device location in the local database, as a sync does.
     *
     * @param deviceLocation The device location to store.
     */
    private suspend fun storeDeviceLocation(deviceLocation: DeviceLocation) {
        dependency.get().database.deviceLocationQueries.upsertDeviceLocation(DeviceLocation = deviceLocation.toDeviceLocationSchema())
    }

    /** Verifies that the device location list displays a stored device location, without an add action, and that tapping its row navigates to its detail screen. */
    @Test
    fun deviceLocationScreen() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        storeDeviceLocation(deviceLocation = FakeData.deviceLocation)
        val [store, sessionStore] = setDeviceLocationListScreen(useCases = useCases)

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.deviceLocations.size == 1 && sessionStore.state.account != null }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "action_add").assertDoesNotExist()

        onNodeWithTag(testTag = "device_location_list").assertIsDisplayed()
        onNodeWithTag(testTag = "device_location_list").count(count = 1)

        onNodeWithTag(testTag = "device_location_row_0").assertIsDisplayed().performClick()
        val deviceLocationDetailScreen = Screen.DeviceLocationDetail(uuid = FakeData.deviceLocation.uuid.toString())
        assertEquals(expected = listOf(deviceLocationDetailScreen), actual = router.backStack.toList())
        waitUntil { store.state.openDeviceLocationUuid == store.state.deviceLocations.first().deviceLocation.uuid.toString() }
    }

    /** Verifies that the selected device location follows the device location detail screen in the backstack, however it got there. */
    @Test
    fun selectionFollowsDetailScreen() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val otherDeviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)
        storeDeviceLocation(deviceLocation = FakeData.deviceLocation)
        storeDeviceLocation(deviceLocation = otherDeviceLocation)
        val [store, _] = setDeviceLocationListScreen(useCases = useCases)

        waitUntil { store.state.deviceLocations.size == 2 }
        fun selectedUuids() = store.state.let { state -> state.deviceLocations.map { it.deviceLocation.uuid.toString() }.filter { it == state.openDeviceLocationUuid } }

        router.navigate(screen = Screen.DeviceLocationList)
        router.navigate(screen = Screen.DeviceLocationDetail(uuid = otherDeviceLocation.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherDeviceLocation.uuid.toString()) }

        router.navigate(screen = Screen.DeviceLocationDetail(uuid = FakeData.deviceLocation.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(FakeData.deviceLocation.uuid.toString()) }
        router.back()
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }
    }

    /** Verifies that a user granted to read its own device locations lists its own device locations alone. */
    @Test
    fun ownDeviceLocations() = runUITest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.DEVICE_LOCATION to mapOf(PermissionAction.READ to PermissionScope.MINE)))
        mockServer.logins = mockServer.logins + (FakeData.credentials to FakeData.authentication.copy(account = account))
        val useCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.credentials)
        storeDeviceLocation(deviceLocation = FakeData.deviceLocation)
        storeDeviceLocation(deviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid))
        val [store, _] = setDeviceLocationListScreen(useCases = useCases)

        waitUntil { store.state.deviceLocations.size == 1 }
        onNodeWithTag(testTag = "device_location_row_0").assertIsDisplayed()
        assertEquals(expected = listOf(FakeData.deviceLocation.uuid.toString()), actual = store.state.deviceLocations.map { it.deviceLocation.uuid.toString() })
    }

    /** Verifies that the record button is hidden when the device can't provide a location. */
    @Test
    fun recordHiddenWithoutProvider() = runUITest {
        val [store, _] = setDeviceLocationListScreen(useCases = loggedInUseCases())

        waitUntil { store.state.userUuid != null }
        onNodeWithTag(testTag = "device_location_record").assertDoesNotExist()
    }

    /** Verifies that the record button stores the last known location of this device once the location permission is granted. */
    @Test
    fun recordStoresTheLocation() = runUITest {
        ClientFlags.set { it.copy(locationCapture = true) }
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
        val [store, _] = setDeviceLocationListScreen(
            useCases = loggedInUseCases(),
            deviceLocationProvider = AvailableDeviceLocationProvider(),
            permissionManager = GrantingPermissionManager(),
            lastKnownLocation = fix
        )

        waitUntil { store.state.userUuid != null }
        onNodeWithTag(testTag = "device_location_record").assertIsDisplayed().performClick()
        waitUntil { store.state.deviceLocations.map { it.deviceLocation.uuid.toString() } == listOf(fix.uuid.toString()) }
    }

    /** Verifies that the record button shows a message when the location permission is denied. */
    @Test
    fun recordWithoutPermissionShowsAMessage() = runUITest {
        val [store, _] = setDeviceLocationListScreen(useCases = loggedInUseCases(), deviceLocationProvider = AvailableDeviceLocationProvider())

        waitUntil { store.state.userUuid != null }
        onNodeWithTag(testTag = "device_location_record").performClick()
        waitUntil { store.state.message != null }
        onNodeWithText(text = "device_location_permission_denied").assertIsDisplayed()
    }

    /** Verifies that the record button shows a message when the device has no last known location. */
    @Test
    fun recordWithoutLocationShowsAMessage() = runUITest {
        ClientFlags.set { it.copy(locationCapture = true) }
        val [store, _] = setDeviceLocationListScreen(
            useCases = loggedInUseCases(),
            deviceLocationProvider = AvailableDeviceLocationProvider(),
            permissionManager = GrantingPermissionManager()
        )

        waitUntil { store.state.userUuid != null }
        onNodeWithTag(testTag = "device_location_record").performClick()
        waitUntil { store.state.message != null }
        onNodeWithText(text = "device_location_unavailable").assertIsDisplayed()
    }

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
}
