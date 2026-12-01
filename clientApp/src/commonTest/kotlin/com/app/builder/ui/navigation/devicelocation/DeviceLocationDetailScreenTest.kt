package com.app.builder.ui.navigation.devicelocation

import kotlin.test.Test
import kotlin.test.assertTrue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.domain.gateway.UseCases
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.component.user.userLinkPickerStore

class DeviceLocationDetailScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, deviceLocations = true, timePunches = true, tasks = true, buildings = true, equipments = true, materials = true, users = true) }
    }

    /** A device location of the admin user, without a bearing. */
    private val stored = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid, bearing = null)

    /**
     * Renders the device location detail screen of [stored], as the device location entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @return The [DeviceLocationDetailScreenStore] and the [SessionStore] rendered.
     */
    private fun ComposeUiTest.setDeviceLocationDetailScreen(useCases: UseCases): Pair<DeviceLocationDetailScreenStore, SessionStore> {
        val store = DeviceLocationDetailScreenStore(
            state = DeviceLocationDetailScreenState(),
            router = router,
            deviceLocationUseCases = useCases.deviceLocationUseCases,
            userUseCases = useCases.userUseCases,
            authenticationUseCases = useCases.authenticationUseCases,
            deviceLocationUuid = stored.uuid.toString()
        )
        val sessionStore = SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases)
        val filtersStore = FiltersStore(state = FiltersState())
        val userFiltersStore = FiltersStore(state = FiltersState())
        val userPickerStore = userLinkPickerStore(userUseCases = useCases.userUseCases, single = true)

        setUI {
            DeviceLocationDetailScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                userFiltersStore = userFiltersStore,
                userPickerStore = userPickerStore,
                store = store,
            )
        }

        return store to sessionStore
    }

    /** Verifies that the device location detail screen displays the user and the readings of the loaded device location, leaving out the missing ones, with the edit and delete actions for a user with write permission. */
    @Test
    fun deviceLocationDetailScreen() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = stored)
        val (store, sessionStore) = setDeviceLocationDetailScreen(useCases = useCases)

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.deviceLocation != null && store.state.userNames[stored.userUuid] != null && sessionStore.state.account != null }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        listOf("action_add", "action_save").forEach { onNodeWithTag(testTag = it).assertDoesNotExist() }
        listOf("action_edit", "action_delete").forEach { onNodeWithTag(testTag = it).assertIsDisplayed() }

        onNodeWithText(text = FakeData.adminUser.name).assertIsDisplayed()
        onNodeWithText(text = stored.latitude.toString()).assertIsDisplayed()
        onNodeWithText(text = stored.longitude.toString()).assertIsDisplayed()
        listOf(
            "device_location_user_name",
            "device_location_device_time",
            "device_location_fix_time",
            "device_location_latitude",
            "device_location_longitude",
            "device_location_accuracy",
        ).forEach { onNodeWithTag(testTag = it).assertIsDisplayed() }
        onNodeWithTag(testTag = "device_location_bearing").assertDoesNotExist()
    }

    /** Verifies that editing the latitude and saving stores the new latitude. */
    @Test
    fun editDeviceLocation() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = stored)
        val (store, sessionStore) = setDeviceLocationDetailScreen(useCases = useCases)
        waitUntil { store.state.deviceLocation != null && sessionStore.state.account != null }

        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "device_location_user_pick").assertIsDisplayed()
        onNodeWithTag(testTag = "device_location_latitude").performTextReplacement(text = "10.5")
        waitUntil { store.state.latitude == "10.5" }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        assertTrue(actual = useCases.deviceLocationUseCases.observeDeviceLocation(uuid = stored.uuid).first { it?.latitude == 10.5 } != null)
    }

    /** Verifies that a user without write permission views its own device location without the edit and delete actions. */
    @Test
    fun readOnlyWithoutWritePermission() = runUITest {
        // FakeData.account has no device location permission.
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.account)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.credentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = stored.copy(userUuid = FakeData.user.uuid))
        val (store, sessionStore) = setDeviceLocationDetailScreen(useCases = useCases)

        waitUntil { store.state.deviceLocation != null && sessionStore.state.account != null }
        onNodeWithTag(testTag = "device_location_latitude").assertIsDisplayed()
        listOf("action_edit", "action_delete").forEach { onNodeWithTag(testTag = it).assertDoesNotExist() }
    }
}
