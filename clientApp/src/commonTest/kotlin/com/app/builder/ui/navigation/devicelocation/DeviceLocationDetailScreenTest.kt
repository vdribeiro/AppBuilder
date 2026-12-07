package com.app.builder.ui.navigation.devicelocation

import kotlin.test.Test
import kotlin.test.assertTrue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
        val store = store {
            DeviceLocationDetailScreenStore(
                state = DeviceLocationDetailScreenState(),
                router = router,
                deviceLocationUseCases = useCases.deviceLocationUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                deviceLocationUuid = stored.uuid.toString()
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }

        setUI {
            DeviceLocationDetailScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = store,
            )
        }

        return store to sessionStore
    }

    /** Verifies that the device location detail screen displays the user and the readings of the loaded device location, leaving out the missing ones, with the delete action and no edit action for a user with write permission. */
    @Test
    fun deviceLocationDetailScreen() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = stored)
        val [store, sessionStore] = setDeviceLocationDetailScreen(useCases = useCases)

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.deviceLocation != null && store.state.userNames[stored.userUuid] != null && sessionStore.state.account != null }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        listOf("action_add", "action_edit", "action_save").forEach { onNodeWithTag(testTag = it).assertDoesNotExist() }
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()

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
        onNodeWithTag(testTag = "device_location_show_map").assertExists()
    }

    /** Verifies that a user without write permission views its own device location without the delete action. */
    @Test
    fun readOnlyWithoutWritePermission() = runUITest {
        // FakeData.account has no device location permission.
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.account)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.credentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = stored.copy(userUuid = FakeData.user.uuid))
        val [store, sessionStore] = setDeviceLocationDetailScreen(useCases = useCases)

        waitUntil { store.state.deviceLocation != null && sessionStore.state.account != null }
        onNodeWithTag(testTag = "device_location_latitude").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }
}
