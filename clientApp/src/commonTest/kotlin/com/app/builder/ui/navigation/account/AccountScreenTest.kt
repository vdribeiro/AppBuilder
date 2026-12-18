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
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.http.TEMPORARY_PASSWORD
import com.app.builder.data.http.TEMPORARY_PIN
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.authentication.toAccountSchema
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.role.Role
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.account.PermissionItem
import com.app.builder.ui.feature.account.RoleForm
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.account.toPermissionItems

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
                roleUseCases = useCases.roleUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                userUuid = userUuid
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }

        setUI { AccountScreen(sessionStore = sessionStore, store = store) }

        return store to sessionStore
    }

    /**
     * Builds the permission item of a permission type, as the permission selector sends it once edited.
     *
     * @param permissionType The permission type of the item.
     * @param actions The scope each action is granted in.
     * @return The permission item.
     */
    private fun permissionItem(permissionType: PermissionType, actions: Map<PermissionAction, PermissionScope>): PermissionItem =
        mapOf(permissionType to actions).toPermissionItems().single { it.id == permissionType.name }

    /** A role holding the permissions of [FakeData.account]. */
    private val reader = Role(name = "Reader", description = "Reads everything", permissions = FakeData.account.permissions)

    /** A role granted every action on tasks. */
    private val manager = Role(name = "Manager", description = "Manages tasks", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full))

    /**
     * Renders the account screen of [FakeData.user] with the given roles stored, and starts editing the account.
     *
     * @param roles The roles to store.
     * @return The account store and the admin's use cases.
     */
    private suspend fun ComposeUiTest.editAccountWithRoles(vararg roles: Role): Pair<AccountScreenStore, UseCases> {
        val useCases = storedUserUseCases()
        roles.forEach { useCases.roleUseCases.upsertRole(role = it) }
        val [store, _] = setAccountScreen(useCases = useCases)
        waitUntil { store.state.savedAccount != null && store.state.accountWritable && store.state.roles.size == roles.size }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        return store to useCases
    }

    /** Verifies that the role shown is the one whose permissions equal the account's, with its description, among the roles that are not deleted, sorted by name. */
    @Test
    fun roleMatchingThePermissionsIsShown() = runUITest {
        val useCases = storedUserUseCases()
        listOf(reader, manager, Role(name = "Auditor", deletedAt = now())).forEach { useCases.roleUseCases.upsertRole(role = it) }
        val [store, _] = setAccountScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.roles.size == 2 }
        assertEquals(expected = listOf(manager, reader), actual = store.state.roles.toList())
        assertEquals(expected = reader, actual = store.state.role)
        onNodeWithTag(testTag = "role_dropdown").performScrollTo().assertTextEquals("Reader").assertIsNotEnabled()
        onNodeWithTag(testTag = "role_description").assertTextEquals("Reads everything")
        onNodeWithTag(testTag = "role_save").assertDoesNotExist()
        onNodeWithTag(testTag = "role_delete").assertDoesNotExist()
    }

    /** Verifies that an account whose permissions no role holds shows the custom role, without a description, and that its delete button is disabled. */
    @Test
    fun customRoleWithoutAMatch() = runUITest {
        val [store, _] = editAccountWithRoles(manager)

        assertNull(actual = store.state.role)
        onNodeWithTag(testTag = "role_dropdown").performScrollTo().assertTextEquals("role_custom").assertIsEnabled()
        onNodeWithTag(testTag = "role_description").assertDoesNotExist()
        onNodeWithTag(testTag = "role_save").assertIsEnabled()
        onNodeWithTag(testTag = "role_delete").assertIsNotEnabled()
        store.send(action = AccountScreenAction.OpenRoleDeleteDialog)
        waitForIdle()
        assertFalse(actual = store.state.roleDeleteDialogOpen)
    }

    /** Verifies that selecting a role copies its permissions into the edited account, which saving stores, and that an unknown role changes nothing. */
    @Test
    fun selectRoleCopiesItsPermissions() = runUITest {
        val [store, useCases] = editAccountWithRoles(reader, manager)

        store.send(action = AccountScreenAction.SelectRole(roleUuid = uuid().toString()))
        waitForIdle()
        assertEquals(expected = reader, actual = store.state.role)

        store.send(action = AccountScreenAction.SelectRole(roleUuid = manager.uuid.toString()))
        waitUntil { store.state.role == manager }
        assertEquals(expected = manager.permissions, actual = store.state.item?.account?.permissions)
        assertEquals(expected = manager.uuid, actual = store.state.preferredRoleUuid)
        assertEquals(expected = FakeData.account.permissions, actual = store.state.savedAccount?.permissions)
        onNodeWithTag(testTag = "role_dropdown").performScrollTo().assertTextEquals("Manager")
        onNodeWithTag(testTag = "TASK_DELETE_all").assertIsOn()
        onNodeWithTag(testTag = "USER_READ_all").assertIsOff()

        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }
        assertEquals(expected = manager.permissions, actual = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).first { it?.permissions == manager.permissions }?.permissions)
        assertEquals(expected = manager, actual = store.state.role)
    }

    /** Verifies that the role picked from the dropdown is the one selected. */
    @Test
    fun selectRoleFromTheDropdown() = runUITest {
        val [store, _] = editAccountWithRoles(reader, manager)

        onNodeWithTag(testTag = "role_dropdown").performScrollTo().performClick()
        onNodeWithText(text = "Manager").performClick()

        waitUntil { store.state.role == manager }
        assertEquals(expected = manager.permissions, actual = store.state.item?.account?.permissions)
    }

    /** Verifies that toggling a permission of an account with a role shows the custom role, or the other role that holds the resulting permissions. */
    @Test
    fun togglePermissionLeavesTheRole() = runUITest {
        val materialReader = Role(name = "Material reader", permissions = mapOf(PermissionType.MATERIAL to PermissionType.MATERIAL.readOnly))
        val materialManager = Role(name = "Material manager", permissions = mapOf(PermissionType.MATERIAL to PermissionType.MATERIAL.full))
        val [store, _] = editAccountWithRoles(materialManager, materialReader)
        store.send(action = AccountScreenAction.SelectRole(roleUuid = materialManager.uuid.toString()))
        waitUntil { store.state.role == materialManager }

        onNodeWithTag(testTag = "MATERIAL_DELETE_all").performScrollTo().performClick()
        waitUntil { store.state.item?.account?.permissions == mapOf(PermissionType.MATERIAL to PermissionType.MATERIAL.full - PermissionAction.DELETE) }
        assertNull(actual = store.state.role)
        onNodeWithTag(testTag = "role_dropdown").performScrollTo().assertTextEquals("role_custom")

        store.send(action = AccountScreenAction.TogglePermission(permission = permissionItem(permissionType = PermissionType.MATERIAL, actions = PermissionType.MATERIAL.readOnly)))
        waitUntil { store.state.role == materialReader }
        onNodeWithTag(testTag = "role_dropdown").performScrollTo().assertTextEquals("Material reader")
    }

    /** Verifies that among several roles holding the account's permissions the one selected last is shown, and the first by name before any is selected. */
    @Test
    fun selectedRoleIsShownAmongRolesWithTheSamePermissions() = runUITest {
        val twin = reader.copy(uuid = uuid(), name = "Twin")
        val [store, _] = editAccountWithRoles(reader, twin)

        assertEquals(expected = reader, actual = store.state.role)
        store.send(action = AccountScreenAction.SelectRole(roleUuid = twin.uuid.toString()))
        waitUntil { store.state.role == twin }
        assertEquals(expected = FakeData.account.permissions, actual = store.state.item?.account?.permissions)
    }

    /** Verifies that saving the permissions of an account under a name no role has creates a role with them, the name and the description trimmed, and selects it. */
    @Test
    fun saveNewRole() = runUITest {
        val [store, useCases] = editAccountWithRoles(manager)

        onNodeWithTag(testTag = "role_save").performScrollTo().performClick()
        waitUntil { store.state.roleSaveDialog != null }
        assertEquals(expected = RoleForm(), actual = store.state.roleSaveDialog)
        onNodeWithTag(testTag = "role_save_dialog").assertIsDisplayed()
        onNodeWithTag(testTag = "role_name_taken").assertDoesNotExist()
        onNodeWithTag(testTag = "role_same_permissions").assertDoesNotExist()
        onNodeWithText(text = "role_save_dialog_confirm").assertIsNotEnabled()

        onNodeWithTag(testTag = "role_name").performTextReplacement(text = " Viewer ")
        onNodeWithTag(testTag = "role_description_input").performTextReplacement(text = " Views everything ")
        waitUntil { store.state.roleSaveDialog == RoleForm(name = " Viewer ", description = " Views everything ") }
        assertFalse(actual = store.state.roleNameTaken)
        onNodeWithText(text = "role_save_dialog_confirm").assertIsEnabled().performClick()
        waitUntil { store.state.roleSaveDialog == null && store.state.role?.name == "Viewer" }

        val saved = useCases.roleUseCases.observeRoles().first { it.size == 2 }.single { it.name == "Viewer" }
        assertEquals(expected = "Views everything", actual = saved.description)
        assertEquals(expected = FakeData.account.permissions, actual = saved.permissions)
        assertEquals(expected = saved.uuid, actual = store.state.preferredRoleUuid)
        onNodeWithTag(testTag = "role_save_dialog").assertDoesNotExist()
        onNodeWithTag(testTag = "role_dropdown").performScrollTo().assertTextEquals("Viewer")
    }

    /** Verifies that the role save dialog starts from the name and the description of the role the permissions match, and that dismissing it saves nothing. */
    @Test
    fun roleSaveDialogStartsFromTheMatchedRole() = runUITest {
        val [store, useCases] = editAccountWithRoles(reader, manager)

        onNodeWithTag(testTag = "role_save").performScrollTo().performClick()
        waitUntil { store.state.roleSaveDialog != null }
        assertEquals(expected = RoleForm(name = "Reader", description = "Reads everything"), actual = store.state.roleSaveDialog)
        assertTrue(actual = store.state.roleNameTaken)
        assertNull(actual = store.state.roleSamePermissions)
        onNodeWithTag(testTag = "role_name_taken").assertIsDisplayed()
        onNodeWithTag(testTag = "role_same_permissions").assertDoesNotExist()

        onNodeWithText(text = "role_save_dialog_cancel").performClick()
        waitUntil { store.state.roleSaveDialog == null }
        assertEquals(expected = setOf(reader, manager), actual = useCases.roleUseCases.observeRoles().first().toSet())
    }

    /** Verifies that the role save dialog warns when a role has the name, ignoring its case, and that confirming replaces the permissions and the description of that role, which is then the one selected. */
    @Test
    fun saveRoleOverwritesTheRoleWithTheName() = runUITest {
        val [store, useCases] = editAccountWithRoles(manager)

        store.send(action = AccountScreenAction.OpenRoleSaveDialog)
        waitUntil { store.state.roleSaveDialog != null }
        onNodeWithTag(testTag = "role_name").performTextReplacement(text = "manager")
        onNodeWithTag(testTag = "role_description_input").performTextReplacement(text = "Reads everything")
        waitUntil { store.state.roleSaveDialog == RoleForm(name = "manager", description = "Reads everything") }
        assertTrue(actual = store.state.roleNameTaken)
        onNodeWithTag(testTag = "role_name_taken").assertIsDisplayed()

        onNodeWithText(text = "role_save_dialog_confirm").performClick()
        waitUntil { store.state.roleSaveDialog == null && store.state.role?.uuid == manager.uuid }

        val saved = useCases.roleUseCases.observeRoles().first { roles -> roles.any { it.name == "manager" } }.single()
        assertEquals(expected = manager.uuid, actual = saved.uuid)
        assertEquals(expected = "Reads everything", actual = saved.description)
        assertEquals(expected = FakeData.account.permissions, actual = saved.permissions)
        assertTrue(actual = saved.modifiedAt > manager.modifiedAt)
        assertEquals(expected = manager.uuid, actual = store.state.preferredRoleUuid)
    }

    /** Verifies that the role save dialog warns, naming it, when a role other than the one named holds the same permissions, and that the role saved under the new name is the one selected. */
    @Test
    fun saveRoleWarnsAboutARoleWithTheSamePermissions() = runUITest {
        val [store, useCases] = editAccountWithRoles(reader)

        store.send(action = AccountScreenAction.OpenRoleSaveDialog)
        waitUntil { store.state.roleSaveDialog != null }
        assertNull(actual = store.state.roleSamePermissions)
        onNodeWithTag(testTag = "role_name").performTextReplacement(text = "Viewer")
        waitUntil { store.state.roleSaveDialog?.name == "Viewer" }
        assertFalse(actual = store.state.roleNameTaken)
        assertEquals(expected = "Reader", actual = store.state.roleSamePermissions)
        onNodeWithTag(testTag = "role_same_permissions").assertIsDisplayed()
        onNodeWithTag(testTag = "role_name_taken").assertDoesNotExist()

        onNodeWithText(text = "role_save_dialog_confirm").performClick()
        waitUntil { store.state.roleSaveDialog == null && store.state.role?.name == "Viewer" }
        assertEquals(expected = setOf("Reader", "Viewer"), actual = useCases.roleUseCases.observeRoles().first { it.size == 2 }.map { it.name }.toSet())
    }

    /** Verifies that a role is not saved under a blank name. */
    @Test
    fun saveRoleNeedsAName() = runUITest {
        val [store, useCases] = editAccountWithRoles(manager)

        store.send(action = AccountScreenAction.OpenRoleSaveDialog)
        store.send(action = AccountScreenAction.ChangeRoleName(name = "  "))
        waitUntil { store.state.roleSaveDialog?.name == "  " }
        store.send(action = AccountScreenAction.SaveRole)
        waitForIdle()

        assertEquals(expected = RoleForm(name = "  "), actual = store.state.roleSaveDialog)
        assertEquals(expected = listOf(manager), actual = useCases.roleUseCases.observeRoles().first())
    }

    /** Verifies that deleting the matched role asks for confirmation, that cancelling keeps the role, and that confirming marks it as deleted and shows the custom role, the account keeping its permissions. */
    @Test
    fun deleteRole() = runUITest {
        val [store, useCases] = editAccountWithRoles(reader, manager)

        onNodeWithTag(testTag = "role_delete").performScrollTo().assertIsEnabled().performClick()
        waitUntil { store.state.roleDeleteDialogOpen }
        onNodeWithTag(testTag = "role_delete_dialog").assertIsDisplayed()
        onNodeWithText(text = "role_delete_dialog_cancel").performClick()
        waitUntil { !store.state.roleDeleteDialogOpen }
        assertEquals(expected = reader, actual = store.state.role)

        onNodeWithTag(testTag = "role_delete").performScrollTo().performClick()
        onNodeWithText(text = "role_delete_dialog_confirm").performClick()
        waitUntil { !store.state.roleDeleteDialogOpen && store.state.role == null }

        val deleted = useCases.roleUseCases.observeRole(uuid = reader.uuid).first { it?.deletedAt != null }
        assertEquals(expected = deleted?.deletedAt, actual = deleted?.modifiedAt)
        assertEquals(expected = listOf(manager), actual = store.state.roles.toList())
        assertNull(actual = store.state.preferredRoleUuid)
        assertEquals(expected = FakeData.account.permissions, actual = store.state.item?.account?.permissions)
        onNodeWithTag(testTag = "role_delete_dialog").assertDoesNotExist()
        onNodeWithTag(testTag = "role_dropdown").performScrollTo().assertTextEquals("role_custom")
        onNodeWithTag(testTag = "role_delete").assertIsNotEnabled()
    }

    /** Verifies that a role cannot be selected for the own account, whose role dropdown is disabled while editing. */
    @Test
    fun ownRoleIsNotChanged() = runUITest {
        val useCases = storedUserUseCases()
        useCases.roleUseCases.upsertRole(role = manager)
        val [store, _] = setAccountScreen(useCases = useCases, userUuid = FakeData.adminUser.uuid.toString())

        waitUntil { store.state.savedAccount != null && store.state.accountWritable && store.state.own && store.state.roles.size == 1 }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "role_dropdown").performScrollTo().assertIsNotEnabled()
        store.send(action = AccountScreenAction.SelectRole(roleUuid = manager.uuid.toString()))
        waitForIdle()

        assertEquals(expected = FakeData.adminAccount.permissions, actual = store.state.item?.account?.permissions)
        assertNull(actual = store.state.preferredRoleUuid)
    }

    /** Verifies that a user who cannot edit accounts sees the role of its account, and can neither save nor delete a role. */
    @Test
    fun rolesAreNotSavedWithoutAccountEdit() = runUITest {
        val useCases = storedUserUseCases()
        useCases.roleUseCases.upsertRole(role = reader)
        useCases.authenticationUseCases.login(credentials = FakeData.credentials)
        val [store, sessionStore] = setAccountScreen(useCases = useCases)

        waitUntil { store.state.savedAccount != null && store.state.roles.size == 1 && sessionStore.state.user?.name == FakeData.user.name }
        assertFalse(actual = store.state.accountWritable)
        assertEquals(expected = reader, actual = store.state.role)
        onNodeWithTag(testTag = "role_dropdown").performScrollTo().assertTextEquals("Reader")
        onNodeWithTag(testTag = "role_save").assertDoesNotExist()
        onNodeWithTag(testTag = "role_delete").assertDoesNotExist()

        store.send(action = AccountScreenAction.OpenRoleSaveDialog)
        store.send(action = AccountScreenAction.OpenRoleDeleteDialog)
        store.send(action = AccountScreenAction.DeleteRole)
        waitForIdle()
        assertNull(actual = store.state.roleSaveDialog)
        assertFalse(actual = store.state.roleDeleteDialogOpen)
        assertNull(actual = useCases.roleUseCases.observeRole(uuid = reader.uuid).first()?.deletedAt)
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
        onNodeWithTag(testTag = "MATERIAL_READ_all").assertIsOn().assertIsNotEnabled()
        onNodeWithTag(testTag = "MATERIAL_EDIT_all").assertIsOff()
        onNodeWithTag(testTag = "MATERIAL_READ_mine").assertDoesNotExist()
        onNodeWithTag(testTag = "BUILDING_READ_mine").assertIsOn().assertIsNotEnabled()
        onNodeWithTag(testTag = "BUILDING_EDIT_mine").assertIsOff()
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
        onNodeWithTag(testTag = "ACCOUNT_EDIT_all").assertIsOn().assertIsNotEnabled()
        store.send(action = AccountScreenAction.TogglePermission(permission = permissionItem(permissionType = PermissionType.ACCOUNT, actions = emptyMap())))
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
        onNodeWithTag(testTag = "TASK_EDIT_all").assertIsEnabled().performScrollTo().performClick()
        waitUntil { store.state.item?.account?.permissions?.get(PermissionType.TASK) == mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.EDIT to PermissionScope.ALL) }
        onNodeWithTag(testTag = "BUILDING_READ_mine").assertIsNotEnabled()
        onNodeWithTag(testTag = "BUILDING_READ_all").performScrollTo().performClick()
        waitUntil { store.state.item?.account?.permissions?.get(PermissionType.BUILDING)?.get(PermissionAction.READ) == PermissionScope.MINE }
        onNodeWithTag(testTag = "BUILDING_READ_mine").assertIsOn().assertIsEnabled()
        store.send(action = AccountScreenAction.TogglePermission(permission = permissionItem(permissionType = PermissionType.TASK, actions = PermissionType.TASK.full)))
        waitUntil { store.state.item?.account?.permissions?.get(PermissionType.TASK) == PermissionType.TASK.full }
        store.send(action = AccountScreenAction.TogglePermission(permission = permissionItem(permissionType = PermissionType.ACCOUNT, actions = emptyMap())))
        waitUntil { store.state.item?.account?.permissions?.containsKey(PermissionType.ACCOUNT) == false }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val savedAccount = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).first { it?.username == "newuser" }
        assertEquals(expected = PermissionType.TASK.full, actual = savedAccount?.permissions?.get(PermissionType.TASK))
        assertEquals(expected = mapOf(PermissionAction.READ to PermissionScope.MINE), actual = savedAccount?.permissions?.get(PermissionType.BUILDING))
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
        store.send(action = AccountScreenAction.TogglePermission(permission = permissionItem(permissionType = PermissionType.TASK, actions = PermissionType.TASK.full).copy(id = "UNKNOWN", name = "unknown")))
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
