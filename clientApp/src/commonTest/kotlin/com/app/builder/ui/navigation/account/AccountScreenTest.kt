package com.app.builder.ui.navigation.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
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
import com.app.builder.core.locale.now
import com.app.builder.data.http.TEMPORARY_PASSWORD
import com.app.builder.data.http.TEMPORARY_PIN
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.authentication.toAccountSchema
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.account.PermissionItem
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore

class AccountScreenTest: TestCase() {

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
     * Renders the account screen of the user with [userUuid], as the user entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @param userUuid The UUID of the user whose account is displayed.
     * @return The account store and the session store rendered.
     */
    private fun ComposeUiTest.setAccountScreen(
        useCases: UseCases,
        userUuid: String = FakeData.user.uuid.toString()
    ): Pair<AccountScreenStore, SessionStore> {
        val store = store {
            AccountScreenStore(
                state = AccountScreenState(),
                userUseCases = useCases.userUseCases,
                accountUseCases = useCases.accountUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                userUuid = userUuid
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }

        setUI { AccountScreen(sessionStore = sessionStore, store = store) }

        return store to sessionStore
    }

    /** Verifies that an active account is shown read only, without a password, and can be edited and disabled. */
    @Test
    fun viewAccount() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases())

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

    /** Verifies that resetting another user's password asks for confirmation, then shows the temporary password once, and that cancelling leaves it as it is. */
    @Test
    fun resetPassword() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases())

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "account_reset_password").performScrollTo().assertIsDisplayed().performClick()
        onNodeWithTag(testTag = "reset_password_dialog").assertIsDisplayed()
        onNodeWithText(text = "account_reset_password_cancel").performClick()
        waitUntil { !store.state.resetPasswordDialogOpen }
        assertNull(actual = store.state.temporaryPassword)

        onNodeWithTag(testTag = "account_reset_password").performScrollTo().performClick()
        onNodeWithText(text = "account_reset_password_confirm").performClick()
        waitUntil { store.state.temporaryPassword != null }
        assertEquals(expected = TEMPORARY_PASSWORD, actual = store.state.temporaryPassword)
        assertFalse(actual = store.state.toString().contains(other = TEMPORARY_PASSWORD))
        onNodeWithTag(testTag = "temporary_password_dialog").assertIsDisplayed()
        onNodeWithText(text = TEMPORARY_PASSWORD).assertIsDisplayed()

        onNodeWithText(text = "account_temporary_password_done").performClick()
        waitUntil { store.state.temporaryPassword == null }
        onNodeWithTag(testTag = "temporary_password_dialog").assertDoesNotExist()
    }

    /** Verifies that a failed reset shows a message and no temporary password. */
    @Test
    fun resetPasswordOffline() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases())

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        ClientFlags.set { it.copy(http = false) }
        onNodeWithTag(testTag = "account_reset_password").performScrollTo().performClick()
        onNodeWithText(text = "account_reset_password_confirm").performClick()
        waitUntil { store.state.message == "account_unable_to_reset_password" }
        assertNull(actual = store.state.temporaryPassword)
    }

    /** Verifies that the password reset is offered neither on the own account nor to a user who cannot edit accounts. */
    @Test
    fun resetPasswordNotOffered() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases(), userUuid = FakeData.adminUser.uuid.toString())

        waitUntil { store.state.savedAccount != null && store.state.accountWritable && store.state.own }
        onNodeWithTag(testTag = "account_reset_password").assertDoesNotExist()
        store.send(action = AccountScreenAction.OpenResetPasswordDialog)
        waitForIdle()
        assertFalse(actual = store.state.resetPasswordDialogOpen)
    }

    /** Verifies that a user who cannot edit accounts views its own account read only, without any of the edit buttons. */
    @Test
    fun readOnlyAccount() = runUITest {
        val [store, sessionStore] = setAccountScreen(useCases = storedUserUseCases(credentials = FakeData.credentials))

        waitUntil { store.state.savedAccount != null && sessionStore.state.user?.name == FakeData.user.name }
        assertFalse(actual = store.state.accountWritable)
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that a user who can edit accounts can edit the username of its own account, but neither its permissions nor its disabled state. */
    @Test
    fun ownAccount() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases(), userUuid = FakeData.adminUser.uuid.toString())

        waitUntil { store.state.savedAccount != null && store.state.accountWritable && store.state.own }
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
        store.send(action = AccountScreenAction.Delete)

        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNode(matcher = SemanticsMatcher.keyIsDefined(key = SemanticsProperties.EditableText) and hasText(text = FakeData.adminAccount.username)).assertIsEnabled()
        onNodeWithTag(testTag = "${PermissionType.ACCOUNT.name}_write").assertIsOn().assertIsNotEnabled()
        store.send(action = AccountScreenAction.TogglePermission(permission = PermissionItem(id = PermissionType.ACCOUNT.name, read = false, write = false)))
        waitForIdle()

        assertEquals(expected = store.state.savedAccount, actual = store.state.item?.account)
        assertNull(actual = store.state.savedAccount?.deletedAt)
    }

    /** Verifies that saving persists the edited account, including its toggled permissions, and goes back to viewing it. */
    @Test
    fun saveAccount() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setAccountScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNode(matcher = SemanticsMatcher.keyIsDefined(key = SemanticsProperties.EditableText) and hasText(text = FakeData.account.username)).assertIsEnabled().performTextReplacement(text = "newuser")
        onNodeWithTag(testTag = "${PermissionType.TASK.name}_write").assertIsEnabled()
        store.send(action = AccountScreenAction.TogglePermission(permission = PermissionItem(id = PermissionType.TASK.name, read = true, write = true)))
        waitUntil { store.state.item?.account?.permissions?.get(PermissionType.TASK) == Permission.WRITE }
        store.send(action = AccountScreenAction.TogglePermission(permission = PermissionItem(id = PermissionType.ACCOUNT.name, read = false, write = false)))
        waitUntil { store.state.item?.account?.permissions?.containsKey(PermissionType.ACCOUNT) == false }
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
        val [store, _] = setAccountScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        store.send(action = AccountScreenAction.ChangeUsername(username = "newuser"))
        waitUntil { store.state.item?.account?.username == "newuser" }
        ClientFlags.set { it.copy(http = false) }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil(timeoutMillis = 10_000) { store.state.message == "account_unable_to_save" }

        assertTrue(actual = store.state.editing)
        assertEquals(expected = FakeData.account.username, actual = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull()?.username)
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()

        store.send(action = AccountScreenAction.DismissMessage)
        waitUntil { store.state.message == null }
    }

    /** Verifies that cancel discards the account edits and goes back to viewing the stored account. */
    @Test
    fun cancelEdit() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases())

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        store.send(action = AccountScreenAction.ChangeUsername(username = "newuser"))
        waitUntil { store.state.item?.account?.username == "newuser" }
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { !store.state.editing }

        assertEquals(expected = FakeData.account.username, actual = store.state.item?.account?.username)
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
    }

    /** Verifies that the delete toggle disables the account, which hides edit, and that it then activates the account again, keeping the screen open. */
    @Test
    fun disableAndActivateAccount() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setAccountScreen(useCases = useCases)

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

    /** Verifies that an invalid user UUID loads nothing. */
    @Test
    fun invalidUserUuid() = runUITest {
        val [store, sessionStore] = setAccountScreen(useCases = storedUserUseCases(), userUuid = "invalid")

        waitUntil { sessionStore.state.account != null }
        waitForIdle()
        assertEquals(expected = AccountScreenState(), actual = store.state)
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that toggling a permission for an unknown entity type leaves the account unchanged. */
    @Test
    fun toggleUnknownPermission() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases())

        waitUntil { store.state.item?.account != null }
        val account = store.state.item?.account
        store.send(action = AccountScreenAction.TogglePermission(permission = PermissionItem(id = "UNKNOWN", name = "unknown", read = true, write = true)))
        waitForIdle()
        assertEquals(expected = account, actual = store.state.item?.account)
    }

    /** Verifies that the minimum tag login tier is shown only while the account can log in with a tag, following the switch while editing, and is edited and saved with the account of another user. */
    @Test
    fun changeTagLoginTier() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setAccountScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithText(text = "account_tag_login_tier_tag").performScrollTo().assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "login_method_${LoginMethod.TAG.name}").performScrollTo().performClick()
        waitUntil { store.state.item?.account?.loginMethods == setOf(LoginMethod.PASSWORD) }
        onNodeWithText(text = "account_tag_login_tier").assertDoesNotExist()
        onNodeWithTag(testTag = "login_method_${LoginMethod.TAG.name}").performScrollTo().performClick()
        waitUntil { store.state.item?.account?.loginMethods == setOf(LoginMethod.PASSWORD, LoginMethod.TAG) }
        onNodeWithText(text = "account_tag_login_tier_pin").performScrollTo().performClick()
        waitUntil { store.state.item?.account?.minTagLoginTier == TagLoginTier.PIN }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }
        assertEquals(expected = TagLoginTier.PIN, actual = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).first { it?.minTagLoginTier == TagLoginTier.PIN }?.minTagLoginTier)
    }

    /** Verifies that the minimum tag login tier of the own account is left as it is. */
    @Test
    fun ownTagLoginTierIsNotChanged() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases(), userUuid = FakeData.adminUser.uuid.toString())

        waitUntil { store.state.savedAccount != null && store.state.own }
        store.send(action = AccountScreenAction.ChangeTagLoginTier(tier = TagLoginTier.PIN))
        waitForIdle()
        assertEquals(expected = TagLoginTier.TAG, actual = store.state.item?.account?.minTagLoginTier)
    }

    /** Verifies that removing the tag of an account is offered only while it has one, asks for confirmation, and that a failed removal shows a message. */
    @Test
    fun removeTag() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setAccountScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        assertFalse(actual = store.state.tagRemovable)
        onNodeWithTag(testTag = "account_remove_tag").assertDoesNotExist()
        store.send(action = AccountScreenAction.OpenRemoveTagDialog)
        waitForIdle()
        assertFalse(actual = store.state.removeTagDialogOpen)

        dependency.get().database.accountQueries.upsertAccount(Account = FakeData.account.copy(tagCreatedAt = now(), modifiedAt = now()).toAccountSchema())
        waitUntil { store.state.tagRemovable }
        onNodeWithTag(testTag = "account_remove_tag").performScrollTo().assertIsDisplayed().performClick()
        onNodeWithTag(testTag = "remove_tag_dialog").assertIsDisplayed()
        onNodeWithText(text = "account_remove_tag_cancel").performClick()
        waitUntil { !store.state.removeTagDialogOpen }

        onNodeWithTag(testTag = "account_remove_tag").performScrollTo().performClick()
        onNodeWithText(text = "account_remove_tag_confirm").performClick()
        waitUntil { !store.state.removeTagDialogOpen && !store.state.removingTag }
        assertNull(actual = store.state.message)

        ClientFlags.set { it.copy(http = false) }
        store.send(action = AccountScreenAction.RemoveTag)
        waitUntil { store.state.message == "account_unable_to_remove_tag" }
    }

    /** Verifies that the login methods are edited and saved with the account of another user, never leaving it without one, and that the password reset is not offered once the account can't log in with a password. */
    @Test
    fun changeLoginMethods() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setAccountScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "account_reset_password").performScrollTo().assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "login_method_${LoginMethod.TAG.name}").performScrollTo().assertIsOn().performClick()
        waitUntil { store.state.item?.account?.loginMethods == setOf(LoginMethod.PASSWORD) }
        onNodeWithTag(testTag = "login_method_${LoginMethod.PASSWORD.name}").performScrollTo().assertIsOn().performClick()
        waitForIdle()
        assertEquals(expected = setOf(LoginMethod.PASSWORD), actual = store.state.item?.account?.loginMethods)

        onNodeWithTag(testTag = "login_method_${LoginMethod.TAG.name}").performScrollTo().assertIsOff().performClick()
        waitUntil { store.state.item?.account?.loginMethods == setOf(LoginMethod.PASSWORD, LoginMethod.TAG) }
        onNodeWithTag(testTag = "login_method_${LoginMethod.PASSWORD.name}").performScrollTo().performClick()
        waitUntil { store.state.item?.account?.loginMethods == setOf(LoginMethod.TAG) }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }
        assertEquals(expected = setOf(LoginMethod.TAG), actual = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).first { it?.loginMethods == setOf(LoginMethod.TAG) }?.loginMethods)
        waitUntil { !store.state.passwordResettable }
        onNodeWithTag(testTag = "account_reset_password").assertDoesNotExist()
    }

    /** Verifies that the login methods of the own account are left as they are. */
    @Test
    fun ownLoginMethodsAreNotChanged() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases(), userUuid = FakeData.adminUser.uuid.toString())

        waitUntil { store.state.savedAccount != null && store.state.own }
        store.send(action = AccountScreenAction.ToggleLoginMethod(loginMethod = LoginMethod.TAG, allowed = false))
        waitForIdle()
        assertEquals(expected = setOf(LoginMethod.PASSWORD, LoginMethod.TAG), actual = store.state.item?.account?.loginMethods)
    }

    /** Verifies that resetting the PIN of another user's account is offered only while it has a tag, asks for confirmation, then shows the temporary PIN once, masked when printed, and that a failed reset shows a message. */
    @Test
    fun resetPin() = runUITest {
        val [store, _] = setAccountScreen(useCases = storedUserUseCases())

        waitUntil { store.state.savedAccount != null && store.state.accountWritable }
        onNodeWithTag(testTag = "account_reset_pin").assertDoesNotExist()
        dependency.get().database.accountQueries.upsertAccount(Account = FakeData.account.copy(tagCreatedAt = now(), modifiedAt = now()).toAccountSchema())
        waitUntil { store.state.pinResettable }

        onNodeWithTag(testTag = "account_reset_pin").performScrollTo().assertIsDisplayed().performClick()
        onNodeWithTag(testTag = "reset_pin_dialog").assertIsDisplayed()
        onNodeWithText(text = "account_reset_pin_cancel").performClick()
        waitUntil { !store.state.resetPinDialogOpen }
        assertNull(actual = store.state.temporaryPin)

        onNodeWithTag(testTag = "account_reset_pin").performScrollTo().performClick()
        onNodeWithText(text = "account_reset_pin_confirm").performClick()
        waitUntil { store.state.temporaryPin != null }
        assertEquals(expected = TEMPORARY_PIN, actual = store.state.temporaryPin)
        assertFalse(actual = store.state.toString().contains(other = TEMPORARY_PIN))
        onNodeWithTag(testTag = "temporary_pin_dialog").assertIsDisplayed()
        onNodeWithText(text = "account_temporary_pin_done").performClick()
        waitUntil { store.state.temporaryPin == null }

        ClientFlags.set { it.copy(http = false) }
        store.send(action = AccountScreenAction.ResetPin)
        waitUntil { store.state.message == "account_unable_to_reset_pin" }
        assertNull(actual = store.state.temporaryPin)
    }
}
