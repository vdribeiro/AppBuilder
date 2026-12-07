package com.app.builder.ui.navigation.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.TimePunch
import com.app.builder.domain.User
import com.app.builder.domain.UserCredentials
import com.app.builder.domain.gateway.UseCases
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.component.list.UserItem
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.component.user.userLinkPickerStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class TimePunchDetailScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, timePunches = true, tasks = true, buildings = true, equipments = true, materials = true, users = true) }
    }

    /** A manual time punch of the admin user, half a minute into its minute. */
    private val stored = TimePunch(
        userUuid = FakeData.adminUser.uuid,
        time = Instant.parse(input = "2020-01-01T09:00:30Z"),
    )

    /**
     * The stores rendered by [setTimePunchDetailScreen].
     *
     * @property store The time punch detail store.
     * @property sessionStore The session store.
     * @property userPickerStore The user picker store.
     */
    private data class TimePunchStores(
        val store: TimePunchDetailScreenStore,
        val sessionStore: SessionStore,
        val userPickerStore: LinkPickerStore<User, UserItem>,
    )

    /**
     * Stores [stored] as the admin, then logs in with [credentials].
     *
     * @param credentials The credentials to log in with once the time punch is stored.
     * @return The admin's [UseCases].
     */
    private suspend fun storedTimePunchUseCases(credentials: UserCredentials = FakeData.adminCredentials): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.timePunchUseCases.upsertTimePunch(timePunch = stored)
        if (credentials != FakeData.adminCredentials) useCases.authenticationUseCases.login(credentials = credentials)
        return useCases
    }

    /**
     * Renders the time punch detail screen of the time punch with [timePunchUuid] with a single user picker, as the time punch entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @param timePunchUuid The UUID of the time punch to display.
     * @param new Whether the time punch is new and not stored yet.
     * @return The [TimePunchStores] rendered.
     */
    private fun ComposeUiTest.setTimePunchDetailScreen(useCases: UseCases, timePunchUuid: Uuid = stored.uuid, new: Boolean = false): TimePunchStores {
        val store = store {
            TimePunchDetailScreenStore(
                state = TimePunchDetailScreenState(),
                router = router,
                timePunchUseCases = useCases.timePunchUseCases,
                userUseCases = useCases.userUseCases,
                deviceLocationUseCases = useCases.deviceLocationUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                timePunchUuid = timePunchUuid.toString(),
                new = new
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }
        val userFiltersStore = store { FiltersStore(state = FiltersState()) }
        val userPickerStore = store { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) }

        setUI {
            TimePunchDetailScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                userFiltersStore = userFiltersStore,
                userPickerStore = userPickerStore,
                store = store,
            )
        }

        return TimePunchStores(store = store, sessionStore = sessionStore, userPickerStore = userPickerStore)
    }

    /** Verifies that the time punch detail screen displays the user, time and source of the loaded time punch. */
    @Test
    fun timePunchDetailScreen() = runUITest {
        val [store, _, _] = setTimePunchDetailScreen(useCases = storedTimePunchUseCases())

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.timePunch != null && store.state.userNames[stored.userUuid] != null }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()

        onNodeWithText(text = "time_punch_user_name").assertIsDisplayed()
        onNodeWithText(text = FakeData.adminUser.name).assertIsDisplayed()
        onNodeWithTag(testTag = "time_punch_time").assertIsDisplayed()
        onNodeWithText(text = "time_punch_time").assertIsDisplayed()
        onNodeWithText(text = "time_punch_source").assertIsDisplayed()
        onNodeWithText(text = "time_punch_source_manual").assertIsDisplayed()
    }

    /** Verifies that the location recorded with the time punch shows its coordinates, and opens the device location detail screen when clicked. */
    @Test
    fun locationOpensTheDeviceLocation() = runUITest {
        val useCases = storedTimePunchUseCases()
        val deviceLocation = FakeData.deviceLocation.copy(userUuid = FakeData.adminUser.uuid)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deviceLocation)
        useCases.timePunchUseCases.upsertTimePunch(timePunch = stored.copy(deviceLocationUuid = deviceLocation.uuid))
        val [store, _, _] = setTimePunchDetailScreen(useCases = useCases)

        waitUntil { store.state.deviceLocation != null }
        onNodeWithText(text = "time_punch_location").assertIsDisplayed()
        onNodeWithTag(testTag = "time_punch_location").performScrollTo().performClick()

        waitUntil { router.backStack.isNotEmpty() }
        assertEquals(expected = listOf<Screen>(Screen.DeviceLocationDetail(uuid = deviceLocation.uuid.toString())), actual = router.backStack.toList())
    }

    /** Verifies that a time punch without a recorded location shows no location. */
    @Test
    fun noLocationWithoutDeviceLocation() = runUITest {
        val [store, _, _] = setTimePunchDetailScreen(useCases = storedTimePunchUseCases())

        waitUntil { store.state.timePunch != null }
        onNodeWithTag(testTag = "time_punch_location").assertDoesNotExist()
    }

    /** Verifies that a user with write permission views the time punch read only, with the edit and delete buttons available. */
    @Test
    fun viewTimePunch() = runUITest {
        val [store, sessionStore, _] = setTimePunchDetailScreen(useCases = storedTimePunchUseCases())

        waitUntil { store.state.timePunch != null && sessionStore.state.account != null }
        assertFalse(actual = store.state.editing)
        onNodeWithTag(testTag = "time_punch_user_pick").assertDoesNotExist()
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
        onNodeWithTag(testTag = "action_cancel").assertDoesNotExist()
    }

    /** Verifies that a user without write permission views the time punch read only, without any of the edit buttons. */
    @Test
    fun readOnlyTimePunch() = runUITest {
        val [store, sessionStore, _] = setTimePunchDetailScreen(useCases = storedTimePunchUseCases(credentials = FakeData.credentials))

        waitUntil { store.state.timePunch != null && sessionStore.state.user?.name == FakeData.user.name }
        onNodeWithTag(testTag = "time_punch_time").assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
        onNodeWithTag(testTag = "action_cancel").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that the viewed time punch follows the changes to the stored time punch. */
    @Test
    fun viewFollowsTimePunch() = runUITest {
        val useCases = storedTimePunchUseCases()
        val [store, _, _] = setTimePunchDetailScreen(useCases = useCases)
        val time = Instant.parse(input = "2021-06-01T18:00:00Z")

        waitUntil { store.state.timePunch != null }
        useCases.timePunchUseCases.upsertTimePunch(timePunch = stored.copy(time = time, modifiedAt = now()))

        waitUntil { store.state.timePunch?.time == time }
    }

    /** Verifies that the edit button swaps the buttons, opens the user to picking, and makes the time open its picker, which changes the time when confirmed and keeps it when dismissed. */
    @Test
    fun editTime() = runUITest {
        val [store, sessionStore, _] = setTimePunchDetailScreen(useCases = storedTimePunchUseCases())

        waitUntil { store.state.timePunch != null && sessionStore.state.account != null }
        onNodeWithTag(testTag = "time_punch_time").performClick()
        onNodeWithText(text = "time_punch_picker_apply").assertDoesNotExist()

        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        onNodeWithTag(testTag = "time_punch_user_pick").assertIsDisplayed()

        onNodeWithTag(testTag = "time_punch_time").performClick()
        onNodeWithText(text = "time_punch_picker_cancel").assertIsDisplayed().performClick()
        waitForIdle()
        onNodeWithText(text = "time_punch_picker_apply").assertDoesNotExist()
        assertEquals(expected = stored.time, actual = store.state.timePunch?.time)

        onNodeWithTag(testTag = "time_punch_time").performClick()
        onNodeWithText(text = "time_punch_picker_apply").assertIsDisplayed().performClick()
        waitUntil { store.state.timePunch?.time == Instant.parse(input = "2020-01-01T09:00:00Z") }
        onNodeWithText(text = "time_punch_picker_apply").assertDoesNotExist()
    }

    /** Verifies that the save button persists the edited time and goes back to viewing the time punch. */
    @Test
    fun saveTimePunch() = runUITest {
        val useCases = storedTimePunchUseCases()
        val [store, sessionStore, _] = setTimePunchDetailScreen(useCases = useCases)
        val time = Instant.parse(input = "2020-01-01T09:00:00Z")

        waitUntil { store.state.timePunch != null && sessionStore.state.account != null }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "time_punch_time").performClick()
        onNodeWithText(text = "time_punch_picker_apply").performClick()
        waitUntil { store.state.timePunch?.time == time }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val saved = useCases.timePunchUseCases.observeTimePunch(uuid = stored.uuid).first { it?.time == time }
        assertEquals(expected = stored.userUuid, actual = saved?.userUuid)
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
    }

    /** Verifies that the cancel button discards the edited time, reloads the stored time punch and goes back to viewing it. */
    @Test
    fun cancelEdit() = runUITest {
        val useCases = storedTimePunchUseCases()
        val [store, sessionStore, _] = setTimePunchDetailScreen(useCases = useCases)

        waitUntil { store.state.timePunch != null && sessionStore.state.account != null }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "time_punch_time").performClick()
        onNodeWithText(text = "time_punch_picker_apply").performClick()
        waitUntil { store.state.timePunch?.time != stored.time }
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { !store.state.editing }

        waitUntil { store.state.timePunch?.time == stored.time }
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertDoesNotExist()
        assertEquals(expected = stored.time, actual = useCases.timePunchUseCases.observeTimePunch(uuid = stored.uuid).first()?.time)
    }

    /** Verifies that the delete action soft deletes the time punch, bumping its modification time, and navigates back. */
    @Test
    fun deleteTimePunch() = runUITest {
        val useCases = storedTimePunchUseCases()

        router.navigate(screen = Screen.TimePunchList, option = Router.NavOption.ADD)
        router.navigate(screen = Screen.TimePunchDetail(uuid = stored.uuid.toString()), option = Router.NavOption.ADD)

        val [store, sessionStore, _] = setTimePunchDetailScreen(useCases = useCases)

        waitUntil { store.state.timePunch != null && sessionStore.state.account != null }
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed().performClick()
        waitUntil { router.backStack.size == 1 }

        assertEquals(expected = listOf<Any>(Screen.TimePunchList), actual = router.backStack.toList())
        val deleted = useCases.timePunchUseCases.observeTimePunch(uuid = stored.uuid).first { it?.deletedAt != null }
        assertNotNull(actual = deleted?.deletedAt)
        assertEquals(expected = deleted.deletedAt, actual = deleted.modifiedAt)
    }

    /** Verifies that a deleted time punch hides edit, and that its delete toggle restores it, clearing its deletion, bumping its modification time, keeping viewing it and showing edit again. */
    @Test
    fun restoreTimePunch() = runUITest {
        val useCases = storedTimePunchUseCases()
        val deletedTimePunch = stored.copy(deletedAt = now())
        useCases.timePunchUseCases.upsertTimePunch(timePunch = deletedTimePunch)
        val [store, sessionStore, _] = setTimePunchDetailScreen(useCases = useCases)

        waitUntil { store.state.timePunch?.deletedAt != null && sessionStore.state.account != null }
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed().performClick()
        waitUntil { store.state.timePunch?.deletedAt == null }

        val restored = useCases.timePunchUseCases.observeTimePunch(uuid = stored.uuid).first { it?.deletedAt == null }
        assertTrue(actual = restored!!.modifiedAt > deletedTimePunch.modifiedAt)
        assertTrue(actual = router.backStack.isEmpty())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
    }

    /** Verifies that the edit and delete buttons stay hidden while the time punch is not loaded, here because it does not exist. */
    @Test
    fun missingTimePunch() = runUITest {
        val [store, sessionStore, _] = setTimePunchDetailScreen(useCases = storedTimePunchUseCases(), timePunchUuid = uuid())

        waitUntil { sessionStore.state.account != null }
        waitForIdle()
        assertNull(actual = store.state.timePunch)
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that a new time punch opens in edit mode for the current user, with its user open to picking and only the save and cancel buttons, and is not stored yet. */
    @Test
    fun newTimePunch() = runUITest {
        val useCases = storedTimePunchUseCases()
        val timePunchUuid = uuid()
        val [store, sessionStore, _] = setTimePunchDetailScreen(useCases = useCases, timePunchUuid = timePunchUuid, new = true)

        waitUntil { store.state.timePunch != null && sessionStore.state.account != null }
        assertTrue(actual = store.state.editing)
        assertTrue(actual = store.state.new)
        assertEquals(expected = timePunchUuid, actual = store.state.timePunch?.uuid)
        assertEquals(expected = FakeData.adminUser.uuid, actual = store.state.timePunch?.userUuid)
        onNodeWithTag(testTag = "time_punch_user_pick").assertIsDisplayed()
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
        assertNull(actual = useCases.timePunchUseCases.observeTimePunch(uuid = timePunchUuid).first())
    }

    /** Verifies that a user picked in the picker and confirmed becomes the user of a new time punch, which is stored for that user once saved. */
    @Test
    fun saveNewTimePunchForPickedUser() = runUITest {
        val useCases = storedTimePunchUseCases()
        val other = FakeData.user.copy(uuid = uuid(), name = "Jane Doe")
        useCases.userUseCases.upsertUser(user = other)
        val timePunchUuid = uuid()
        val [store, sessionStore, userPickerStore] = setTimePunchDetailScreen(useCases = useCases, timePunchUuid = timePunchUuid, new = true)

        waitUntil { store.state.timePunch != null && sessionStore.state.account != null && userPickerStore.state.items.any { it.uuid == other.uuid.toString() } }
        onNodeWithTag(testTag = "time_punch_user_pick").performClick()
        waitUntil { userPickerStore.state.open }
        assertEquals(expected = setOf(element = FakeData.adminUser.uuid), actual = userPickerStore.state.picked.toSet())
        onNodeWithTag(testTag = "user_row_${userPickerStore.state.items.indexOfFirst { it.uuid == other.uuid.toString() }}").performClick()
        waitUntil { userPickerStore.state.picked.toSet() == setOf(element = other.uuid) }
        onNode(matcher = hasTestTag(testTag = "action_save") and hasAnyAncestor(matcher = hasTestTag(testTag = "user_picker"))).performClick()
        waitUntil { !userPickerStore.state.open && store.state.timePunch?.userUuid == other.uuid }

        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        assertFalse(actual = store.state.new)
        val saved = useCases.timePunchUseCases.observeTimePunch(uuid = timePunchUuid).first { it != null }
        assertEquals(expected = other.uuid, actual = saved?.userUuid)
        assertEquals(expected = TimePunch.Source.MANUAL, actual = saved?.source)
        onNodeWithTag(testTag = "time_punch_user_pick").assertDoesNotExist()
        onNodeWithText(text = other.name).assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
    }

    /** Verifies that a user picked in the picker and confirmed while editing becomes the user of a stored time punch once saved. */
    @Test
    fun saveTimePunchForPickedUser() = runUITest {
        val useCases = storedTimePunchUseCases()
        val other = FakeData.user.copy(uuid = uuid(), name = "Jane Doe")
        useCases.userUseCases.upsertUser(user = other)
        val [store, sessionStore, userPickerStore] = setTimePunchDetailScreen(useCases = useCases)

        waitUntil { store.state.timePunch != null && sessionStore.state.account != null && userPickerStore.state.items.any { it.uuid == other.uuid.toString() } }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "time_punch_user_pick").performClick()
        waitUntil { userPickerStore.state.open }
        assertEquals(expected = setOf(element = stored.userUuid), actual = userPickerStore.state.picked.toSet())
        onNodeWithTag(testTag = "user_row_${userPickerStore.state.items.indexOfFirst { it.uuid == other.uuid.toString() }}").performClick()
        waitUntil { userPickerStore.state.picked.toSet() == setOf(element = other.uuid) }
        onNode(matcher = hasTestTag(testTag = "action_save") and hasAnyAncestor(matcher = hasTestTag(testTag = "user_picker"))).performClick()
        waitUntil { !userPickerStore.state.open && store.state.timePunch?.userUuid == other.uuid }

        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val saved = useCases.timePunchUseCases.observeTimePunch(uuid = stored.uuid).first { it?.userUuid == other.uuid }
        assertEquals(expected = stored.time, actual = saved?.time)
        onNodeWithTag(testTag = "time_punch_user_pick").assertDoesNotExist()
        onNodeWithText(text = other.name).assertIsDisplayed()
    }

    /** Verifies that canceling a new time punch leaves the screen without storing it. */
    @Test
    fun cancelNewTimePunch() = runUITest {
        val useCases = storedTimePunchUseCases()
        val timePunchUuid = uuid()

        router.navigate(screen = Screen.TimePunchList, option = Router.NavOption.ADD)
        router.navigate(screen = Screen.TimePunchDetail(uuid = timePunchUuid.toString(), new = true), option = Router.NavOption.ADD)

        val [store, _, _] = setTimePunchDetailScreen(useCases = useCases, timePunchUuid = timePunchUuid, new = true)

        waitUntil { store.state.timePunch != null }
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { router.backStack.size == 1 }

        assertEquals(expected = listOf<Any>(Screen.TimePunchList), actual = router.backStack.toList())
        assertNull(actual = useCases.timePunchUseCases.observeTimePunch(uuid = timePunchUuid).first())
    }

    /** Verifies that the metadata section starts collapsed, and that its expand button and its header row each expand and collapse its entries. */
    @Test
    fun metadataSectionExpandsAndCollapses() = runUITest {
        val [store] = setTimePunchDetailScreen(useCases = storedTimePunchUseCases())

        waitUntil { store.state.timePunch != null }
        onNodeWithTag(testTag = "section_metadata").assertExists()
        onNodeWithText(text = stored.uuid.toString()).assertDoesNotExist()

        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        onNodeWithText(text = stored.uuid.toString()).assertExists()
        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        onNodeWithText(text = stored.uuid.toString()).assertDoesNotExist()

        onNodeWithTag(testTag = "section_metadata_header").performScrollTo().performClick()
        onNodeWithText(text = stored.uuid.toString()).assertExists()
        onNodeWithTag(testTag = "section_metadata_header").performScrollTo().performClick()
        onNodeWithText(text = stored.uuid.toString()).assertDoesNotExist()
    }
}
