package com.app.builder.ui.navigation.devicelocation

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.devicelocation.toDeviceLocationSchema
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore

class DeviceLocationDetailScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, deviceLocations = true, timePunches = true, tasks = true, buildings = true, equipments = true, materials = true) }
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

    /** Verifies that the device location detail screen displays the user and the readings of the loaded device location, leaving out the missing ones, with the delete action and no edit action for a user granted every action. */
    @Test
    fun deviceLocationDetailScreen() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = stored)
        val [store, sessionStore] = setDeviceLocationDetailScreen(useCases = useCases)

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.item?.userName != null && sessionStore.state.account != null }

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

    /**
     * Logs [FakeData.user] in with an account granted the given device location actions, and stores a device location of that user under the UUID of [stored].
     *
     * @param actions The scope each device location action is granted in.
     * @return The use cases of the user.
     */
    private suspend fun ownerUseCases(vararg actions: Pair<PermissionAction, PermissionScope>): UseCases {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.DEVICE_LOCATION to actions.toMap()))
        mockServer.logins = mockServer.logins + (FakeData.credentials to FakeData.authentication.copy(account = account))
        val useCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.credentials)
        dependency.get().database.deviceLocationQueries.upsertDeviceLocation(DeviceLocation = stored.copy(userUuid = FakeData.user.uuid).toDeviceLocationSchema())
        return useCases
    }

    /** Verifies that a user granted only to read its own device locations views its own device location without the delete action. */
    @Test
    fun readOnlyWithoutDeleteAction() = runUITest {
        val [store, sessionStore] = setDeviceLocationDetailScreen(useCases = ownerUseCases(PermissionAction.READ to PermissionScope.MINE))

        waitUntil { store.state.item != null && sessionStore.state.account != null }
        onNodeWithTag(testTag = "device_location_latitude").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that a user granted to delete its own device locations is offered the delete action on its own device location, which deletes it. */
    @Test
    fun deleteOwnDeviceLocation() = runUITest {
        val useCases = ownerUseCases(PermissionAction.READ to PermissionScope.MINE, PermissionAction.DELETE to PermissionScope.MINE)
        val [store, sessionStore] = setDeviceLocationDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null && sessionStore.state.account != null }
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed().performClick()

        assertNotNull(actual = useCases.deviceLocationUseCases.observeDeviceLocation(uuid = stored.uuid).first { it?.deletedAt != null })
    }
}
