package com.app.builder.ui.navigation.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.DeviceLocation
import com.app.builder.domain.gateway.UseCases
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.count
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class DeviceLocationListScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, locationCapture = true, timePunches = true, tasks = true, buildings = true, equipments = true, materials = true, users = true) }
    }

    /**
     * Renders the device location list screen with its filters store, which seeds the preferences the list store waits for, as the device location entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @return The [DeviceLocationListScreenStore] and the [SessionStore] rendered.
     */
    private fun ComposeUiTest.setDeviceLocationListScreen(useCases: UseCases): Pair<DeviceLocationListScreenStore, SessionStore> {
        val properties = DeviceLocation.Property.entries.map { it.name }.toPersistentList()
        val defaults = AppFile.ActionBarData(
            search = "",
            sortProperty = DeviceLocation.Property.DEVICE_TIME.name,
            sortAscending = false,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases)
        val filtersStore = FiltersStore(
            state = FiltersState(visibleProperties = properties, searchableProperties = properties),
            storageFile = AppFile.DeviceLocationPreferences,
            defaults = defaults
        )
        val store = DeviceLocationListScreenStore(
            state = DeviceLocationListScreenState(),
            router = router,
            deviceLocationUseCases = useCases.deviceLocationUseCases,
            userUseCases = useCases.userUseCases,
            authenticationUseCases = useCases.authenticationUseCases
        )

        setUI {
            DeviceLocationListScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = store
            )
        }

        return store to sessionStore
    }

    /** Verifies that the device location list displays a stored device location, without an add action, and that tapping its row navigates to its detail screen. */
    @Test
    fun deviceLocationScreen() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        val (store, sessionStore) = setDeviceLocationListScreen(useCases = useCases)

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
        waitUntil { store.state.deviceLocations.first().selected }
    }

    /** Verifies that the selected device location follows the device location detail screen in the backstack, however it got there. */
    @Test
    fun selectionFollowsDetailScreen() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val otherDeviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = otherDeviceLocation)
        val (store, _) = setDeviceLocationListScreen(useCases = useCases)

        waitUntil { store.state.deviceLocations.size == 2 }
        fun selectedUuids() = store.state.deviceLocations.filter { it.selected }.map { it.uuid }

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

    /** Verifies that a user without any device location permission lists its own device locations. */
    @Test
    fun ownDeviceLocationsWithoutPermission() = runUITest {
        // FakeData.account has no device location permission, and owns FakeData.deviceLocation.
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.account)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.credentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation)
        val (store, _) = setDeviceLocationListScreen(useCases = useCases)

        waitUntil { store.state.deviceLocations.size == 1 }
        onNodeWithTag(testTag = "device_location_row_0").assertIsDisplayed()
        assertEquals(expected = listOf(FakeData.deviceLocation.uuid.toString()), actual = store.state.deviceLocations.map { it.uuid })
    }
}
