package com.app.builder.ui.navigation.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.User
import com.app.builder.domain.UserCredentials
import com.app.builder.domain.gateway.UseCases
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.button.PermissionItem
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.component.user.userLinkPickerStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class AccountDetailScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /**
     * Stores [FakeData.user] with its account [FakeData.account] as the admin, then logs in with [credentials].
     *
     * @param credentials The credentials to log in with once the user is stored.
     * @return The admin's [UseCases].
     */
    private suspend fun storedUserUseCases(credentials: UserCredentials = FakeData.adminCredentials): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.accountUseCases.createAccount(registrationForm = FakeData.registrationForm)
        if (credentials != FakeData.adminCredentials) useCases.authenticationUseCases.login(credentials = credentials)
        return useCases
    }

    /**
     * Stores a copy of [FakeData.user] that has no account.
     *
     * @param useCases The use cases to store the user with.
     * @return The stored user.
     */
    private suspend fun storedUserWithoutAccount(useCases: UseCases): User =
        FakeData.user.copy(uuid = uuid(), name = "No account").also { useCases.userUseCases.upsertUser(user = it) }

    /**
     * Renders the account detail screen of the user with [userUuid], as the user entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @param userUuid The UUID of the user whose account is displayed.
     * @param new Whether the account is new and not stored yet.
     * @return The account detail store and the session store rendered.
     */
    private fun ComposeUiTest.setAccountDetailScreen(
        useCases: UseCases,
        userUuid: String = FakeData.user.uuid.toString(),
        new: Boolean = false
    ): Pair<AccountDetailScreenStore, SessionStore> {
        val store = store {
            AccountDetailScreenStore(
                state = AccountDetailScreenState(),
                router = router,
                userUseCases = useCases.userUseCases,
                accountUseCases = useCases.accountUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                userUuid = userUuid,
                new = new
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }

        val userPickerStore = store { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) }

        setUI { AccountDetailScreen(sessionStore = sessionStore, filtersStore = filtersStore, userFiltersStore = filtersStore, userPickerStore = userPickerStore, store = store) }

        return store to sessionStore
    }

    /** Verifies that the user link opens the user the account belongs to, and is hidden while the users client feature flag is off. */
    @Test
    fun userLinkOpensTheUser() = runUITest {
        val [store, _] = setAccountDetailScreen(useCases = storedUserUseCases())

        waitUntil { store.state.user != null && store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "account_user").assertDoesNotExist()

        ClientFlags.set { it.copy(users = true) }
        waitUntil { store.state.userReadable }
        onNodeWithTag(testTag = "account_user_${FakeData.user.uuid}").performScrollTo().performClick()

        waitUntil { router.backStack.lastOrNull() == Screen.UserDetail(uuid = FakeData.user.uuid.toString()) }
    }

    /** Verifies that an active account is shown read only, without a password, and can be edited and disabled. */
    @Test
    fun viewAccount() = runUITest {
        val [store, _] = setAccountDetailScreen(useCases = storedUserUseCases())

        waitUntil { store.state.user != null && store.state.savedAccount != null && store.state.accountWritable }
        assertFalse(actual = store.state.editing)
        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithText(text = "account_username").assertIsDisplayed()
        onNode(matcher = SemanticsMatcher.keyIsDefined(key = SemanticsProperties.EditableText) and hasText(text = FakeData.account.username)).assertDoesNotExist()
        onNodeWithText(text = "account_password").assertDoesNotExist()
        onNodeWithTag(testTag = "${PermissionType.TASK.name}_read").assertIsOn().assertIsNotEnabled()
        onNodeWithTag(testTag = "${PermissionType.TASK.name}_write").assertIsOff()
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
    }

    /** Verifies that a user who cannot edit accounts views its own account read only, without any of the edit buttons. */
    @Test
    fun readOnlyAccount() = runUITest {
        val [store, sessionStore] = setAccountDetailScreen(useCases = storedUserUseCases(credentials = FakeData.credentials))

        waitUntil { store.state.savedAccount != null && sessionStore.state.user?.name == FakeData.user.name }
        assertFalse(actual = store.state.accountWritable)
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that saving persists the edited account, including its toggled permissions, and goes back to viewing it. */
    @Test
    fun saveAccount() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setAccountDetailScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNode(matcher = SemanticsMatcher.keyIsDefined(key = SemanticsProperties.EditableText) and hasText(text = FakeData.account.username)).assertIsEnabled().performTextReplacement(text = "newuser")
        onNodeWithTag(testTag = "${PermissionType.TASK.name}_write").assertIsEnabled()
        store.send(action = AccountDetailScreenAction.TogglePermission(permission = PermissionItem(id = PermissionType.TASK.name, read = true, write = true)))
        waitUntil { store.state.account?.permissions?.get(PermissionType.TASK) == Permission.WRITE }
        store.send(action = AccountDetailScreenAction.TogglePermission(permission = PermissionItem(id = PermissionType.ACCOUNT.name, read = false, write = false)))
        waitUntil { store.state.account?.permissions?.containsKey(PermissionType.ACCOUNT) == false }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val savedAccount = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).first { it?.username == "newuser" }
        assertEquals(expected = Permission.WRITE, actual = savedAccount?.permissions?.get(PermissionType.TASK))
        assertNull(actual = savedAccount?.permissions?.get(PermissionType.ACCOUNT))
        assertEquals(expected = savedAccount, actual = store.state.savedAccount)
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
    }

    /** Verifies that a failed account update keeps editing, with the save and cancel buttons, and says the account could not be saved in a message that can be dismissed. */
    @Test
    fun saveAccountOffline() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setAccountDetailScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        store.send(action = AccountDetailScreenAction.ChangeUsername(username = "newuser"))
        waitUntil { store.state.account?.username == "newuser" }
        ClientFlags.set { it.copy(http = false) }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil(timeoutMillis = 10_000) { store.state.message == "account_unable_to_save" }

        assertTrue(actual = store.state.editing)
        assertEquals(expected = FakeData.account.username, actual = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull()?.username)
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()

        store.send(action = AccountDetailScreenAction.DismissMessage)
        waitUntil { store.state.message == null }
    }

    /** Verifies that cancel discards the account edits and goes back to viewing the stored account. */
    @Test
    fun cancelEdit() = runUITest {
        val [store, _] = setAccountDetailScreen(useCases = storedUserUseCases())

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        store.send(action = AccountDetailScreenAction.ChangeUsername(username = "newuser"))
        waitUntil { store.state.account?.username == "newuser" }
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { !store.state.editing }

        assertEquals(expected = FakeData.account.username, actual = store.state.account?.username)
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
    }

    /** Verifies that the delete toggle disables the account, which hides edit, and that it then activates the account again, keeping the screen open. */
    @Test
    fun disableAndActivateAccount() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setAccountDetailScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "action_delete").performClick()
        waitUntil { store.state.savedAccount?.deletedAt != null }

        val disabled = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).first { it?.deletedAt != null }
        assertEquals(expected = disabled?.deletedAt, actual = disabled?.modifiedAt)
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()

        onNodeWithTag(testTag = "action_delete").performClick()
        waitUntil { store.state.savedAccount?.deletedAt == null }

        assertNull(actual = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).first { it?.deletedAt == null }?.deletedAt)
        assertTrue(actual = router.backStack.isEmpty())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
    }

    /** Verifies that a new account opens in edit mode as a draft of its user with a password field, and is not stored yet. */
    @Test
    fun newAccount() = runUITest {
        val useCases = storedUserUseCases()
        val user = storedUserWithoutAccount(useCases = useCases)
        val [store, _] = setAccountDetailScreen(useCases = useCases, userUuid = user.uuid.toString(), new = true)

        waitUntil { store.state.user != null && store.state.accountWritable }
        assertTrue(actual = store.state.editing)
        assertTrue(actual = store.state.new)
        assertEquals(expected = user.uuid, actual = store.state.account?.userUuid)
        assertNull(actual = store.state.savedAccount)
        onNodeWithText(text = user.name).assertIsDisplayed()
        onNodeWithText(text = "account_password").assertIsDisplayed()
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that saving a new account with a username and password creates it for its user and clears the password. */
    @Test
    fun saveNewAccount() = runUITest {
        val useCases = storedUserUseCases()
        val user = storedUserWithoutAccount(useCases = useCases)
        val [store, _] = setAccountDetailScreen(useCases = useCases, userUuid = user.uuid.toString(), new = true)

        waitUntil { store.state.user != null && store.state.accountWritable }
        store.send(action = AccountDetailScreenAction.ChangeUsername(username = "newuser"))
        store.send(action = AccountDetailScreenAction.ChangePassword(password = "secret_password"))
        waitUntil { store.state.password == "secret_password" }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        assertFalse(actual = store.state.new)
        assertEquals(expected = "", actual = store.state.password)
        assertEquals(expected = "newuser", actual = store.state.savedAccount?.username)
        assertEquals(expected = "newuser", actual = useCases.accountUseCases.observeAccount(userUuid = user.uuid).first { it != null }?.username)
        onNodeWithText(text = "account_password").assertDoesNotExist()
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
    }

    /** Verifies that saving a new account with a password the server refuses keeps editing and shows why in a snackbar, in a message that can be dismissed. */
    @Test
    fun saveNewAccountWithRefusedPassword() = runUITest {
        val useCases = storedUserUseCases()
        val user = storedUserWithoutAccount(useCases = useCases)
        val [store, _] = setAccountDetailScreen(useCases = useCases, userUuid = user.uuid.toString(), new = true)

        waitUntil { store.state.user != null && store.state.accountWritable }
        store.send(action = AccountDetailScreenAction.ChangeUsername(username = "newuser"))
        store.send(action = AccountDetailScreenAction.ChangePassword(password = "short"))
        waitUntil { store.state.password == "short" }
        onNodeWithTag(testTag = "action_save").performClick()

        waitUntil(timeoutMillis = 10_000) { store.state.message == "password_too_short" && store.state.messageArgs == persistentListOf("10") }
        waitUntil { onAllNodes(matcher = hasText(text = "password_too_short", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(actual = store.state.editing)
        assertNull(actual = store.state.savedAccount)

        store.send(action = AccountDetailScreenAction.DismissMessage)
        waitUntil { store.state.message == null }
    }

    /** Verifies that failing to create a new account keeps editing it as new, and says the account could not be saved. */
    @Test
    fun saveNewAccountOffline() = runUITest {
        val useCases = storedUserUseCases()
        val user = storedUserWithoutAccount(useCases = useCases)
        val [store, _] = setAccountDetailScreen(useCases = useCases, userUuid = user.uuid.toString(), new = true)

        waitUntil { store.state.user != null && store.state.accountWritable }
        store.send(action = AccountDetailScreenAction.ChangeUsername(username = "newuser"))
        waitUntil { store.state.account?.username == "newuser" }
        ClientFlags.set { it.copy(http = false) }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil(timeoutMillis = 10_000) { store.state.message == "account_unable_to_save" }

        assertTrue(actual = store.state.editing)
        assertTrue(actual = store.state.new)
        assertNull(actual = store.state.savedAccount)
    }

    /** Verifies that canceling a new account leaves the screen without creating it. */
    @Test
    fun cancelNewAccount() = runUITest {
        val useCases = storedUserUseCases()
        val user = storedUserWithoutAccount(useCases = useCases)

        router.navigate(screen = Screen.UserDetail(uuid = user.uuid.toString()), option = Router.NavOption.ADD)
        router.navigate(screen = Screen.AccountDetail(uuid = user.uuid.toString(), new = true), option = Router.NavOption.ADD)

        val [store, _] = setAccountDetailScreen(useCases = useCases, userUuid = user.uuid.toString(), new = true)

        waitUntil { store.state.account != null }
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { router.backStack.size == 1 }

        assertEquals(expected = listOf<Any>(Screen.UserDetail(uuid = user.uuid.toString())), actual = router.backStack.toList())
        assertNull(actual = useCases.accountUseCases.observeAccount(userUuid = user.uuid).firstOrNull())
    }

    /** Verifies that an invalid user UUID loads nothing. */
    @Test
    fun invalidUserUuid() = runUITest {
        val [store, sessionStore] = setAccountDetailScreen(useCases = storedUserUseCases(), userUuid = "invalid")

        waitUntil { sessionStore.state.account != null }
        waitForIdle()
        assertEquals(expected = AccountDetailScreenState(), actual = store.state)
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that toggling a permission for an unknown entity type leaves the account unchanged. */
    @Test
    fun toggleUnknownPermission() = runUITest {
        val [store, _] = setAccountDetailScreen(useCases = storedUserUseCases())

        waitUntil { store.state.account != null }
        val account = store.state.account
        store.send(action = AccountDetailScreenAction.TogglePermission(permission = PermissionItem(id = "UNKNOWN", name = "unknown", read = true, write = true)))
        waitForIdle()
        assertEquals(expected = account, actual = store.state.account)
    }
}
