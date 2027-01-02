package com.app.builder.ui.navigation.user

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.user.User
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.count
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class UserListScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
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

    /**
     * Renders the user list screen with its filters store, which seeds the preferences the list store waits for, as the user entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @return The [UserListScreenStore], the [SessionStore] and the [FiltersStore] rendered.
     */
    private fun ComposeUiTest.setUserListScreen(useCases: UseCases): Triple<UserListScreenStore, SessionStore, FiltersStore> {
        val properties = User.Property.entries.map { it.name }.toPersistentList()
        val defaults = ActionBarFile.Data(
            search = "",
            sortProperty = User.Property.NAME.name,
            sortAscending = true,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store {
            FiltersStore(
                state = FiltersState(visibleProperties = properties, searchableProperties = properties),
                actionBarFile = AppFile.userPreferences,
                defaults = defaults
            )
        }
        val store = store {
            UserListScreenStore(
                state = UserListScreenState(),
                router = router,
                userUseCases = useCases.userUseCases,
                accountUseCases = useCases.accountUseCases,
                roleUseCases = useCases.roleUseCases,
                buildingUserUseCases = useCases.buildingUserUseCases,
                equipmentUserUseCases = useCases.equipmentUserUseCases,
                authenticationUseCases = useCases.authenticationUseCases
            )
        }

        setUI {
            UserListScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = store
            )
        }

        return Triple(first = store, second = sessionStore, third = filtersStore)
    }

    /** Verifies that the user list displays the stored users and their count, and that tapping a row navigates to the detail screen of its user. */
    @Test
    fun userScreen() = runUITest {
        val useCases = loggedInUseCases()
        useCases.userUseCases.upsertUser(user = FakeData.user)
        val [store, sessionStore, filtersStore] = setUserListScreen(useCases = useCases)

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.users.any { it.user.uuid == FakeData.user.uuid } && sessionStore.state.account != null }
        val users = store.state.users

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithText(text = "navigation_user").assertIsSelected()

        onNodeWithTag(testTag = "user_list").assertIsDisplayed()
        onNodeWithTag(testTag = "user_list").count(count = users.size)

        waitUntil { filtersStore.state.count == users.size }
        if (!filtersStore.state.filtersExpanded) onNodeWithTag(testTag = "action_expand").performClick()
        onNodeWithTag(testTag = "action_count").assertTextEquals(users.size.toString())

        onNodeWithTag(testTag = "user_row_0").assertIsDisplayed().performClick()
        val userDetailScreen = Screen.UserDetail(uuid = users.first().user.uuid.toString())
        assertEquals(expected = listOf(userDetailScreen), actual = router.backStack.toList())
        waitUntil { store.state.openUserUuid == users.first().user.uuid.toString() }
    }

    /** Verifies that the account button of a row navigates to the account screen of its user, and that a row without an account has no button. */
    @Test
    fun accountButton() = runUITest {
        val useCases = loggedInUseCases()
        val otherUser = FakeData.user.copy(uuid = uuid(), name = "Other")
        useCases.accountUseCases.createAccount(registrationForm = FakeData.registrationForm)
        useCases.userUseCases.upsertUser(user = otherUser)
        val [store, _, _] = setUserListScreen(useCases = useCases)

        waitUntil { store.state.users.any { it.user.uuid == FakeData.user.uuid && it.account != null } && store.state.users.any { it.user.uuid == otherUser.uuid } }
        val users = store.state.users

        onNodeWithTag(testTag = "user_account_${users.indexOfFirst { it.user.uuid == otherUser.uuid }}").assertDoesNotExist()
        onNodeWithTag(testTag = "user_account_${users.indexOfFirst { it.user.uuid == FakeData.user.uuid }}").assertIsDisplayed().performClick()

        waitUntil { router.backStack.isNotEmpty() }
        assertEquals(expected = listOf(Screen.Account(uuid = FakeData.user.uuid.toString())), actual = router.backStack.toList())
        waitUntil { store.state.openUserUuid == FakeData.user.uuid.toString() }
    }

    /** Verifies that the selected user follows the user detail screen in the backstack, however it got there. */
    @Test
    fun selectionFollowsDetailScreen() = runUITest {
        val useCases = loggedInUseCases()
        val otherUser = FakeData.user.copy(uuid = uuid(), name = "Other")
        useCases.userUseCases.upsertUser(user = FakeData.user)
        useCases.userUseCases.upsertUser(user = otherUser)
        val [store, _, _] = setUserListScreen(useCases = useCases)

        waitUntil { store.state.users.map { it.user.uuid }.containsAll(elements = listOf(FakeData.user.uuid, otherUser.uuid)) }
        fun selectedUuids() = store.state.let { state -> state.users.map { it.user.uuid.toString() }.filter { it == state.openUserUuid } }

        router.navigate(screen = Screen.UserList)
        router.navigate(screen = Screen.UserDetail(uuid = otherUser.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherUser.uuid.toString()) }

        router.navigate(screen = Screen.UserDetail(uuid = FakeData.user.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(FakeData.user.uuid.toString()) }

        router.navigate(screen = Screen.UserDetail(uuid = uuid().toString(), new = true), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }

        router.navigate(screen = Screen.UserDetail(uuid = otherUser.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherUser.uuid.toString()) }
        router.back()
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }
    }

    /** Verifies that the add action opens the detail screen of a new user without storing it. */
    @Test
    fun addUser() = runUITest {
        val useCases = loggedInUseCases()
        val [_, sessionStore, _] = setUserListScreen(useCases = useCases)

        waitUntil { sessionStore.state.account != null }
        onNodeWithTag(testTag = "action_add").assertIsDisplayed().performClick()
        waitUntil { router.backStack.isNotEmpty() }

        val screen = assertIs<Screen.UserDetail>(value = router.backStack.single())
        assertTrue(actual = screen.new)
        assertTrue(actual = useCases.userUseCases.observeUsers().first().none { it.uuid.toString() == screen.uuid })
    }
}
