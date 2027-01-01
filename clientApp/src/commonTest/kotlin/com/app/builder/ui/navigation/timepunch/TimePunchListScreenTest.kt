package com.app.builder.ui.navigation.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.count
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class TimePunchListScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, timePunches = true, tasks = true, buildings = true, equipments = true, materials = true) }
    }

    /**
     * Logs the admin in, then logs in with [credentials].
     *
     * @param credentials The credentials to log in with once the admin is logged in.
     * @return The admin's [UseCases].
     */
    private suspend fun loggedInUseCases(credentials: UserCredentials = FakeData.adminCredentials): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        if (credentials != FakeData.adminCredentials) useCases.authenticationUseCases.login(credentials = credentials)
        return useCases
    }

    /**
     * Renders the time punch list screen with its filters store, which seeds the preferences the list store waits for, as the time punch entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @return The [TimePunchListScreenStore] and the [SessionStore] rendered.
     */
    private fun ComposeUiTest.setTimePunchListScreen(useCases: UseCases): Pair<TimePunchListScreenStore, SessionStore> {
        val properties = TimePunch.Property.entries.map { it.name }.toPersistentList()
        val defaults = ActionBarFile.Data(
            search = "",
            sortProperty = TimePunch.Property.TIME.name,
            sortAscending = false,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store {
            FiltersStore(
                state = FiltersState(visibleProperties = properties, searchableProperties = properties),
                actionBarFile = AppFile.timePunchPreferences,
                defaults = defaults
            )
        }
        val store = store {
            TimePunchListScreenStore(
                state = TimePunchListScreenState(),
                router = router,
                timePunchUseCases = useCases.timePunchUseCases,
                deviceLocationUseCases = useCases.deviceLocationUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases
            )
        }

        setUI {
            TimePunchListScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = store
            )
        }

        return store to sessionStore
    }

    /** Verifies that the time punch list displays a stored time punch and that tapping its row navigates to its detail screen. */
    @Test
    fun timePunchScreen() = runUITest {
        val useCases = loggedInUseCases()
        useCases.timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch)
        val [store, _] = setTimePunchListScreen(useCases = useCases)

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.timePunches.size == 1 }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()

        onNodeWithTag(testTag = "time_punch_list").assertIsDisplayed()
        onNodeWithTag(testTag = "time_punch_list").count(count = 1)

        onNodeWithTag(testTag = "time_punch_row_0").assertIsDisplayed().performClick()
        val timePunchDetailScreen = Screen.TimePunchDetail(uuid = FakeData.timePunch.uuid.toString())
        assertEquals(expected = listOf(timePunchDetailScreen), actual = router.backStack.toList())
        waitUntil { store.state.openTimePunchUuid == store.state.timePunches.first().timePunch.uuid.toString() }
    }

    /** Verifies that the selected time punch follows the time punch detail screen in the backstack, however it got there. */
    @Test
    fun selectionFollowsDetailScreen() = runUITest {
        val useCases = loggedInUseCases()
        val otherTimePunch = TimePunch(userUuid = FakeData.adminUser.uuid)
        useCases.timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch)
        useCases.timePunchUseCases.upsertTimePunch(timePunch = otherTimePunch)
        val [store, _] = setTimePunchListScreen(useCases = useCases)

        waitUntil { store.state.timePunches.size == 2 }
        fun selectedUuids() = store.state.let { state -> state.timePunches.map { it.timePunch.uuid.toString() }.filter { it == state.openTimePunchUuid } }

        router.navigate(screen = Screen.TimePunchList)
        router.navigate(screen = Screen.TimePunchDetail(uuid = otherTimePunch.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherTimePunch.uuid.toString()) }

        router.navigate(screen = Screen.TimePunchDetail(uuid = FakeData.timePunch.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(FakeData.timePunch.uuid.toString()) }

        router.navigate(screen = Screen.TimePunchDetail(uuid = uuid().toString(), new = true), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }

        router.navigate(screen = Screen.TimePunchDetail(uuid = otherTimePunch.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherTimePunch.uuid.toString()) }
        router.back()
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }
    }

    /** Verifies that the report action opens the working hours report while the time punch reports flag is on, and is hidden while the flag is off. */
    @Test
    fun reportOpensTheWorkingHoursReport() = runUITest {
        val [_, sessionStore] = setTimePunchListScreen(useCases = loggedInUseCases())

        waitUntil { sessionStore.state.account != null }
        onNodeWithTag(testTag = "action_report").assertDoesNotExist()

        ClientFlags.set { it.copy(timePunchReports = true) }
        waitForIdle()
        onNodeWithTag(testTag = "action_report").assertIsDisplayed().performClick()
        waitUntil { router.backStack.isNotEmpty() }
        assertEquals(expected = listOf<Screen>(Screen.TimePunchReport), actual = router.backStack.toList())
    }

    /** Verifies that the add action opens the detail screen of a new time punch without storing it. */
    @Test
    fun addTimePunch() = runUITest {
        val useCases = loggedInUseCases()
        val [_, sessionStore] = setTimePunchListScreen(useCases = useCases)

        waitUntil { sessionStore.state.account != null }
        onNodeWithTag(testTag = "action_add").assertIsDisplayed().performClick()
        waitUntil { router.backStack.isNotEmpty() }

        val screen = assertIs<Screen.TimePunchDetail>(value = router.backStack.single())
        assertTrue(actual = screen.new)
        assertTrue(actual = useCases.timePunchUseCases.observeTimePunches().first().none { it.uuid.toString() == screen.uuid })
    }

    /** Verifies that a user without write permission lists the time punches without the add action. */
    @Test
    fun addHiddenWithoutWritePermission() = runUITest {
        val useCases = loggedInUseCases(credentials = FakeData.credentials)
        useCases.timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch)
        val [store, sessionStore] = setTimePunchListScreen(useCases = useCases)

        waitUntil { store.state.timePunches.size == 1 && sessionStore.state.user?.name == FakeData.user.name }
        onNodeWithTag(testTag = "time_punch_row_0").assertIsDisplayed()
        onNodeWithTag(testTag = "action_add").assertDoesNotExist()
    }

    /** Verifies that a user granted to read and create its own time punches is offered the punch button at the bottom end of the list, which stores a manual time punch of their own and lists it. */
    @Test
    fun punchOwnTimePunch() = runUITest {
        val account = FakeData.account.copy(
            permissions = mapOf(PermissionType.TIME_PUNCH to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.MINE))
        )
        mockServer.logins = mockServer.logins + (FakeData.credentials to FakeData.authentication.copy(account = account))
        val useCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.credentials)
        val [store, sessionStore] = setTimePunchListScreen(useCases = useCases)

        waitUntil { store.state.userUuid == FakeData.user.uuid && sessionStore.state.account != null }
        val before = store.state.timePunches.map { it.timePunch.uuid.toString() }
        onNodeWithTag(testTag = "action_add").assertIsDisplayed()
        val list = onNodeWithTag(testTag = "time_punch_list").fetchSemanticsNode().boundsInRoot
        val button = onNodeWithTag(testTag = "time_punch_punch").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(actual = button.left > list.center.x && button.top > list.center.y, message = "The punch button is not at the bottom end of the list: $button in $list")
        onNodeWithTag(testTag = "time_punch_punch").performClick()
        waitUntil { store.state.timePunches.any { it.timePunch.uuid.toString() !in before } }

        val punched = useCases.timePunchUseCases.observeTimePunches().first { timePunches -> timePunches.any { it.uuid.toString() !in before } }.first { it.uuid.toString() !in before }
        assertEquals(expected = FakeData.user.uuid, actual = punched.userUuid)
        assertEquals(expected = TimePunch.Source.MANUAL, actual = punched.source)
        assertTrue(actual = router.backStack.isEmpty())
    }

    /** Verifies that a user granted to read its own time punches without creating them is not offered the punch button. */
    @Test
    fun punchHiddenWithoutCreatePermission() = runUITest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.TIME_PUNCH to mapOf(PermissionAction.READ to PermissionScope.MINE)))
        mockServer.logins = mockServer.logins + (FakeData.credentials to FakeData.authentication.copy(account = account))
        val useCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.credentials)
        val [store, sessionStore] = setTimePunchListScreen(useCases = useCases)

        waitUntil { store.state.userUuid == FakeData.user.uuid && sessionStore.state.account != null }
        onNodeWithTag(testTag = "time_punch_list").assertIsDisplayed()
        onNodeWithTag(testTag = "time_punch_punch").assertDoesNotExist()
    }
}
