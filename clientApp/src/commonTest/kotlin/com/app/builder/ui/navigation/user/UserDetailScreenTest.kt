package com.app.builder.ui.navigation.user

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.building.Building
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPermissions
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.feature.account.PermissionActionItem
import com.app.builder.ui.feature.account.PermissionItem
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.building.BuildingItem
import com.app.builder.ui.feature.building.buildingLinkPickerStore
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.feature.equipment.equipmentLinkPickerStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class UserDetailScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, buildingUsers = true, equipmentUsers = true) }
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
     * The stores of a rendered user detail screen.
     *
     * @property store The user detail store.
     * @property sessionStore The session store.
     * @property buildingPickerStore The building picker store.
     * @property equipmentPickerStore The equipment picker store.
     */
    private data class UserStores(
        val store: UserDetailScreenStore,
        val sessionStore: SessionStore,
        val buildingPickerStore: LinkPickerStore<Building, BuildingItem>,
        val equipmentPickerStore: LinkPickerStore<Equipment, EquipmentItem>,
    )

    /**
     * Builds the user detail store of [FakeData.user] with [useCases].
     *
     * @param useCases The use cases backing the store.
     * @return The [UserDetailScreenStore].
     */
    private fun userStore(useCases: UseCases): UserDetailScreenStore = store {
        UserDetailScreenStore(
            state = UserDetailScreenState(),
            router = router,
            userUseCases = useCases.userUseCases,
            accountUseCases = useCases.accountUseCases,
            roleUseCases = useCases.roleUseCases,
            buildingUserUseCases = useCases.buildingUserUseCases,
            equipmentUserUseCases = useCases.equipmentUserUseCases,
            authenticationUseCases = useCases.authenticationUseCases,
            userUuid = FakeData.user.uuid.toString()
        )
    }

    /**
     * Renders the user detail screen of the user with [userUuid] with an action bar offering every user detail action, as the user entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @param userUuid The UUID of the user to display.
     * @param new Whether the user is new and not stored yet.
     * @return The stores rendered.
     */
    private fun ComposeUiTest.setUserDetailScreen(useCases: UseCases, userUuid: String = FakeData.user.uuid.toString(), new: Boolean = false): UserStores {
        val store = store {
            UserDetailScreenStore(
                state = UserDetailScreenState(),
                router = router,
                userUseCases = useCases.userUseCases,
                accountUseCases = useCases.accountUseCases,
                roleUseCases = useCases.roleUseCases,
                buildingUserUseCases = useCases.buildingUserUseCases,
                equipmentUserUseCases = useCases.equipmentUserUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                userUuid = userUuid,
                new = new
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }
        val buildingFiltersStore = store { FiltersStore(state = FiltersState()) }
        val buildingPickerStore = store { buildingLinkPickerStore(buildingUseCases = useCases.buildingUseCases) }
        val equipmentFiltersStore = store { FiltersStore(state = FiltersState()) }
        val equipmentPickerStore = store { equipmentLinkPickerStore(equipmentUseCases = useCases.equipmentUseCases) }

        setUI {
            UserDetailScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                buildingFiltersStore = buildingFiltersStore,
                buildingPickerStore = buildingPickerStore,
                equipmentFiltersStore = equipmentFiltersStore,
                equipmentPickerStore = equipmentPickerStore,
                store = store
            )
        }

        return UserStores(store = store, sessionStore = sessionStore, buildingPickerStore = buildingPickerStore, equipmentPickerStore = equipmentPickerStore)
    }

    /** Verifies that a user with an active account is shown read only with a link to its account, and can be edited but not deleted. */
    @Test
    fun viewUser() = runUITest {
        val [store, _] = setUserDetailScreen(useCases = storedUserUseCases())

        waitUntil { store.state.item != null && store.state.account != null && store.state.accountWritable }
        assertFalse(actual = store.state.editing)
        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithText(text = FakeData.user.name).assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "user_account_${FakeData.user.uuid}").assertExists()
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that a user with only read permission views the user read only, without any of the edit buttons. */
    @Test
    fun readOnlyUser() = runUITest {
        val [store, sessionStore] = setUserDetailScreen(useCases = storedUserUseCases(credentials = FakeData.credentials))

        waitUntil { store.state.item != null && store.state.accountReadable && sessionStore.state.user?.name == FakeData.user.name }
        assertFalse(actual = store.state.userWritable)
        assertFalse(actual = store.state.accountWritable)
        onNodeWithText(text = FakeData.user.name).assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that a user without the account permission sees the account of its own user, and opens it. */
    @Test
    fun ownAccountShowsWithoutTheAccountPermission() = runUITest {
        val account = FakeData.account.copy(permissions = FakeData.account.permissions - PermissionType.ACCOUNT)
        mockServer.logins = mockServer.logins + (FakeData.credentials to FakeData.authentication.copy(account = account))
        val [store, sessionStore] = setUserDetailScreen(useCases = storedUserUseCases(credentials = FakeData.credentials))

        waitUntil { store.state.item != null && store.state.accountReadable && sessionStore.state.user?.name == FakeData.user.name }
        assertFalse(actual = sessionStore.state.account?.hasPermission(permissionType = PermissionType.ACCOUNT, action = PermissionAction.READ) ?: true)

        onNodeWithTag(testTag = "user_account_${FakeData.user.uuid}").performScrollTo().performClick()
        assertEquals(expected = Screen.Account(uuid = FakeData.user.uuid.toString()), actual = router.backStack.last())
    }

    /** Verifies that the viewed user follows the changes to the stored user, but not while it is being edited. */
    @Test
    fun viewFollowsUser() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setUserDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        useCases.userUseCases.upsertUser(user = FakeData.user.copy(name = "Remote name"))
        waitUntil { store.state.item?.user?.name == "Remote name" }
        onNodeWithText(text = "Remote name").assertIsDisplayed()

        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        useCases.userUseCases.upsertUser(user = FakeData.user.copy(name = "Other name"))
        waitUntil { store.state.savedUser?.name == "Other name" }
        assertEquals(expected = "Remote name", actual = store.state.item?.user?.name)
    }

    /** Verifies that saving persists the edited user, leaves its account as stored, and goes back to viewing it. */
    @Test
    fun saveUser() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setUserDetailScreen(useCases = useCases)

        waitUntil { store.state.account != null && store.state.userWritable }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithText(text = FakeData.user.name).assertIsEnabled().performTextReplacement(text = "New name")
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val savedUser = useCases.userUseCases.observeUser(uuid = FakeData.user.uuid).first { it?.name == "New name" }
        assertTrue(actual = savedUser!!.modifiedAt > FakeData.user.modifiedAt)
        assertEquals(expected = FakeData.account.username, actual = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).first { it != null }?.username)
        onNodeWithText(text = "New name").assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
    }

    /** Verifies that a user whose account is disabled links to it and can be deleted. */
    @Test
    fun userWithDisabledAccountCanBeDeleted() = runUITest {
        val useCases = storedUserUseCases()
        assertNotNull(actual = useCases.accountUseCases.updateAccount(account = FakeData.account.copy(deletedAt = now(), modifiedAt = now())))
        val [store, _] = setUserDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null && store.state.account?.deletedAt != null && store.state.accountReadable }

        onNodeWithTag(testTag = "user_account_${FakeData.user.uuid}").assertExists()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
    }

    /** Verifies that the account link opens the account of the user. */
    @Test
    fun accountLinkOpensTheAccount() = runUITest {
        val [store, _] = setUserDetailScreen(useCases = storedUserUseCases())

        waitUntil { store.state.item != null && store.state.account != null && store.state.accountReadable }
        onNodeWithTag(testTag = "user_account_${FakeData.user.uuid}").performScrollTo().performClick()

        waitUntil { router.backStack.lastOrNull() == Screen.Account(uuid = FakeData.user.uuid.toString()) }
    }

    /** Verifies that cancel discards the user edits and goes back to viewing the stored user. */
    @Test
    fun cancelEdit() = runUITest {
        val useCases = storedUserUseCases()
        val [store, _] = setUserDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null && store.state.userWritable }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithText(text = FakeData.user.name).performTextReplacement(text = "New name")
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { !store.state.editing }

        assertEquals(expected = FakeData.user.name, actual = store.state.item?.user?.name)
        onNodeWithText(text = FakeData.user.name).assert(matcher = !hasSetTextAction())
        assertEquals(expected = FakeData.user.name, actual = useCases.userUseCases.observeUser(uuid = FakeData.user.uuid).first()?.name)
    }

    /** Verifies that a new user opens in edit mode, offering to create its account, and is not stored yet. */
    @Test
    fun newUser() = runUITest {
        val useCases = storedUserUseCases()
        val userUuid = uuid()
        val [store, _] = setUserDetailScreen(useCases = useCases, userUuid = userUuid.toString(), new = true)

        waitUntil { store.state.item != null && store.state.accountWritable }
        assertTrue(actual = store.state.editing)
        assertTrue(actual = store.state.new)
        assertEquals(expected = userUuid, actual = store.state.item?.user?.uuid)
        assertNull(actual = store.state.account)
        onNodeWithTag(testTag = "user_account_link").assertExists()
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        assertNull(actual = useCases.userUseCases.observeUser(uuid = userUuid).first())
    }

    /** Verifies that saving a new user stores it without an account, and then shows no account section. */
    @Test
    fun saveNewUser() = runUITest {
        val useCases = storedUserUseCases()
        val userUuid = uuid()
        val [store, _] = setUserDetailScreen(useCases = useCases, userUuid = userUuid.toString(), new = true)

        waitUntil { store.state.item != null && store.state.userWritable && store.state.accountWritable }
        store.send(action = UserDetailScreenAction.ChangeName(name = "New user"))
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        assertFalse(actual = store.state.new)
        assertNull(actual = store.state.account)
        assertEquals(expected = "New user", actual = useCases.userUseCases.observeUser(uuid = userUuid).first { it != null }?.name)
        assertNull(actual = useCases.accountUseCases.observeAccount(userUuid = userUuid).firstOrNull())
        onNodeWithTag(testTag = "user_account").assertDoesNotExist()
    }

    /** Verifies that canceling a new user leaves the screen without storing it. */
    @Test
    fun cancelNewUser() = runUITest {
        val useCases = storedUserUseCases()
        val userUuid = uuid()

        router.navigate(screen = Screen.UserList, option = Router.NavOption.ADD)
        router.navigate(screen = Screen.UserDetail(uuid = userUuid.toString(), new = true), option = Router.NavOption.ADD)

        val [store, _] = setUserDetailScreen(useCases = useCases, userUuid = userUuid.toString(), new = true)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { router.backStack.size == 1 }

        assertEquals(expected = listOf<Any>(Screen.UserList), actual = router.backStack.toList())
        assertNull(actual = useCases.userUseCases.observeUser(uuid = userUuid).first())
    }

    /** Verifies that a user without an account can be deleted, soft deleting it, bumping its modification time, and navigating back. */
    @Test
    fun deleteUser() = runUITest {
        val useCases = storedUserUseCases()
        val user = FakeData.user.copy(uuid = uuid())
        useCases.userUseCases.upsertUser(user = user)

        router.navigate(screen = Screen.UserList, option = Router.NavOption.ADD)
        router.navigate(screen = Screen.UserDetail(uuid = user.uuid.toString()), option = Router.NavOption.ADD)

        val [store, _] = setUserDetailScreen(useCases = useCases, userUuid = user.uuid.toString())

        waitUntil { store.state.item != null && store.state.accountReadable }
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed().performClick()
        waitUntil { router.backStack.size == 1 }

        assertEquals(expected = listOf<Any>(Screen.UserList), actual = router.backStack.toList())
        val deleted = useCases.userUseCases.observeUser(uuid = user.uuid).first { it?.deletedAt != null }
        assertEquals(expected = deleted?.deletedAt, actual = deleted?.modifiedAt)
    }

    /** Verifies that a deleted user hides edit, and that its delete toggle restores it, keeps viewing it and shows edit again. */
    @Test
    fun restoreUser() = runUITest {
        val useCases = storedUserUseCases()
        val deletedUser = FakeData.user.copy(uuid = uuid(), deletedAt = now())
        useCases.userUseCases.upsertUser(user = deletedUser)
        val [store, _] = setUserDetailScreen(useCases = useCases, userUuid = deletedUser.uuid.toString())

        waitUntil { store.state.item?.user?.deletedAt != null }
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed().performClick()
        waitUntil { store.state.item?.user?.deletedAt == null }

        val restored = useCases.userUseCases.observeUser(uuid = deletedUser.uuid).first { it?.deletedAt == null }
        assertTrue(actual = restored!!.modifiedAt > deletedUser.modifiedAt)
        assertTrue(actual = router.backStack.isEmpty())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
    }

    /** Verifies that the account section offers to create an account only while the user is being edited, that the account dialog fills in the account the user is given, and that saving the user creates it. */
    @Test
    fun createAccountFromTheDialog() = runUITest {
        val useCases = storedUserUseCases()
        val user = FakeData.user.copy(uuid = uuid())
        useCases.userUseCases.upsertUser(user = user)
        val [store, _] = setUserDetailScreen(useCases = useCases, userUuid = user.uuid.toString())

        waitUntil { store.state.item != null && store.state.accountReadable && store.state.accountWritable }
        assertNull(actual = store.state.account)
        onNodeWithTag(testTag = "user_account").assertDoesNotExist()

        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "user_account_link").performScrollTo().performClick()
        waitUntil { store.state.accountDialog != null }
        onNodeWithTag(testTag = "account_dialog").assertExists()

        store.send(action = UserDetailScreenAction.ChangeAccountUsername(username = "created"))
        store.send(action = UserDetailScreenAction.ChangeAccountPassword(password = FakeData.registrationForm.password))
        store.send(action = UserDetailScreenAction.ToggleAccountPermission(permission = PermissionItem(id = PermissionType.TASK.name, actions = persistentListOf(PermissionActionItem(id = PermissionAction.READ.name, all = true)))))
        store.send(action = UserDetailScreenAction.ConfirmAccountDialog)
        waitUntil { store.state.accountDialog == null && store.state.accountForm != null }
        onNodeWithTag(testTag = "user_account_${user.uuid}").assertExists()

        store.send(action = UserDetailScreenAction.Save)
        waitUntil(timeoutMillis = 10_000) { !store.state.editing && store.state.account != null }

        assertNull(actual = store.state.accountForm)
        val account = useCases.accountUseCases.observeAccount(userUuid = user.uuid).first { it != null }
        assertEquals(expected = "created", actual = account?.username)
        assertEquals(expected = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly), actual = account?.permissions)
    }

    /** Verifies that selecting a role in the account dialog gives the account its permissions, that toggling a permission afterwards keeps the others, and that an unknown role changes nothing. */
    @Test
    fun selectRoleInTheAccountDialog() = runUITest {
        val useCases = storedUserUseCases()
        val deleted = FakeData.role.copy(uuid = uuid(), name = "Deleted", deletedAt = now())
        listOf(FakeData.role, deleted).forEach { useCases.roleUseCases.upsertRole(role = it) }
        val user = FakeData.user.copy(uuid = uuid())
        useCases.userUseCases.upsertUser(user = user)
        val [store, _] = setUserDetailScreen(useCases = useCases, userUuid = user.uuid.toString())

        waitUntil { store.state.item != null && store.state.accountWritable && store.state.roles.isNotEmpty() }
        assertEquals(expected = listOf(element = FakeData.role), actual = store.state.roles.toList())
        store.send(action = UserDetailScreenAction.Edit)
        store.send(action = UserDetailScreenAction.OpenAccountDialog)
        waitUntil { store.state.accountDialog != null }
        onNodeWithTag(testTag = "role_dropdown").assertTextEquals("role_custom")

        store.send(action = UserDetailScreenAction.SelectAccountRole(roleUuid = deleted.uuid.toString()))
        waitForIdle()
        assertEquals(expected = emptyMap(), actual = store.state.accountDialog?.permissions)

        store.send(action = UserDetailScreenAction.SelectAccountRole(roleUuid = FakeData.role.uuid.toString()))
        waitUntil { store.state.accountDialog?.preferredRoleUuid == FakeData.role.uuid }
        assertEquals(expected = FakeData.role.permissions, actual = store.state.accountDialog?.permissions)
        onNodeWithTag(testTag = "role_dropdown").assertTextEquals(FakeData.role.name)

        val userRead = PermissionItem(id = PermissionType.USER.name, actions = persistentListOf(PermissionActionItem(id = PermissionAction.READ.name, all = true)))
        store.send(action = UserDetailScreenAction.ToggleAccountPermission(permission = userRead))
        waitUntil { store.state.accountDialog?.permissions == FakeData.role.permissions + (PermissionType.USER to PermissionType.USER.readOnly) }
        onNodeWithTag(testTag = "role_dropdown").assertTextEquals("role_custom")
    }

    /** Verifies that saving a new user with an account the server refuses stores neither the user nor the account, keeps editing, and says why in a message that can be dismissed. */
    @Test
    fun refusedAccountSavesNothing() = runUITest {
        val useCases = storedUserUseCases()
        val userUuid = uuid()
        val [store, _] = setUserDetailScreen(useCases = useCases, userUuid = userUuid.toString(), new = true)

        waitUntil { store.state.item != null && store.state.userWritable && store.state.accountWritable }
        store.send(action = UserDetailScreenAction.ChangeName(name = "New user"))
        store.send(action = UserDetailScreenAction.OpenAccountDialog)
        store.send(action = UserDetailScreenAction.ChangeAccountUsername(username = "refused"))
        store.send(action = UserDetailScreenAction.ChangeAccountPassword(password = "short"))
        store.send(action = UserDetailScreenAction.ConfirmAccountDialog)
        waitUntil { store.state.accountForm != null }

        store.send(action = UserDetailScreenAction.Save)
        waitUntil(timeoutMillis = 10_000) { store.state.message == "password_too_short" }
        onNodeWithText(text = "password_too_short").assertIsDisplayed()

        assertTrue(actual = store.state.editing)
        assertTrue(actual = store.state.new)
        assertNull(actual = useCases.userUseCases.observeUser(uuid = userUuid).first())
        assertNull(actual = useCases.accountUseCases.observeAccount(userUuid = userUuid).firstOrNull())

        store.send(action = UserDetailScreenAction.DismissMessage)
        waitUntil { store.state.message == null }
    }

    /** Verifies that removing the account filled in the dialog, or canceling the edit, gives the user no account. */
    @Test
    fun removeAccountFromTheDialog() = runUITest {
        val useCases = storedUserUseCases()
        val user = FakeData.user.copy(uuid = uuid())
        useCases.userUseCases.upsertUser(user = user)
        val [store, _] = setUserDetailScreen(useCases = useCases, userUuid = user.uuid.toString())

        waitUntil { store.state.item != null && store.state.accountWritable }
        store.send(action = UserDetailScreenAction.Edit)
        store.send(action = UserDetailScreenAction.OpenAccountDialog)
        store.send(action = UserDetailScreenAction.ChangeAccountUsername(username = "created"))
        store.send(action = UserDetailScreenAction.ConfirmAccountDialog)
        waitUntil { store.state.accountForm != null }

        store.send(action = UserDetailScreenAction.RemoveAccount)
        waitUntil { store.state.accountForm == null }

        store.send(action = UserDetailScreenAction.OpenAccountDialog)
        store.send(action = UserDetailScreenAction.ConfirmAccountDialog)
        waitUntil { store.state.accountForm != null }
        store.send(action = UserDetailScreenAction.Cancel)
        waitUntil { !store.state.editing }

        assertNull(actual = store.state.accountForm)
        assertNull(actual = useCases.accountUseCases.observeAccount(userUuid = user.uuid).firstOrNull())
    }

    /** Verifies that an invalid user UUID loads nothing. */
    @Test
    fun invalidUserUuid() = runUITest {
        val [store, sessionStore] = setUserDetailScreen(useCases = storedUserUseCases(), userUuid = "invalid")

        waitUntil { sessionStore.state.account != null }
        waitForIdle()
        assertEquals(expected = UserDetailScreenState(), actual = store.state)
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that the linked buildings and equipments are listed, and selecting one opens it. */
    @Test
    fun linksAreListed() = runUITest {
        val useCases = storedUserUseCases()
        useCases.buildingUseCases.upsertBuilding(building = FakeData.building)
        useCases.buildingUserUseCases.upsertBuildingUser(buildingUser = FakeData.buildingUser)
        useCases.equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)
        useCases.equipmentUserUseCases.upsertEquipmentUser(equipmentUser = FakeData.equipmentUser)
        val [store, _] = setUserDetailScreen(useCases = useCases)

        waitUntil { store.state.buildings.isNotEmpty() && store.state.equipments.isNotEmpty() && store.state.buildingLinks.canRead && store.state.equipmentLinks.canRead }
        onNodeWithTag(testTag = "user_buildings").assertExists()
        onNodeWithTag(testTag = "user_equipments").assertExists()

        onNodeWithTag(testTag = "user_buildings_${FakeData.building.uuid}").performScrollTo().performClick()
        waitUntil { router.backStack.lastOrNull() == Screen.BuildingDetail(uuid = FakeData.building.uuid.toString()) }

        onNodeWithTag(testTag = "user_equipments_${FakeData.equipment.uuid}").performScrollTo().performClick()
        waitUntil { router.backStack.lastOrNull() == Screen.EquipmentDetail(uuid = FakeData.equipment.uuid.toString()) }
    }

    /** Verifies that a building ticked in the picker and confirmed is listed, and linked to the user once saved. */
    @Test
    fun addBuilding() = runUITest {
        val useCases = storedUserUseCases()
        useCases.buildingUseCases.upsertBuilding(building = FakeData.building)
        val [store, _, buildingPickerStore] = setUserDetailScreen(useCases = useCases)

        waitUntil { store.state.account != null && buildingPickerStore.state.candidates.isNotEmpty() && store.state.buildingLinks.canEdit }
        onNodeWithTag(testTag = "user_buildings_link").assertDoesNotExist()
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "user_buildings_link").performScrollTo().performClick()
        waitUntil { buildingPickerStore.state.open }
        onNodeWithTag(testTag = "building_row_0").performClick()
        waitUntil { buildingPickerStore.state.picked.isNotEmpty() }
        onNode(matcher = hasTestTag(testTag = "action_save") and hasAnyAncestor(matcher = hasTestTag(testTag = "building_picker"))).performClick()
        waitUntil { !buildingPickerStore.state.open && store.state.buildings.isNotEmpty() }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val buildings = useCases.buildingUserUseCases.observeBuildingsOfUser(userUuid = FakeData.user.uuid).first { it.isNotEmpty() }
        assertEquals(expected = listOf(element = FakeData.building), actual = buildings)
    }

    /** Verifies that an equipment ticked in the picker and confirmed is listed, and linked to the user once saved. */
    @Test
    fun addEquipment() = runUITest {
        val useCases = storedUserUseCases()
        useCases.equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)
        val [store, _, _, equipmentPickerStore] = setUserDetailScreen(useCases = useCases)

        waitUntil { store.state.account != null && equipmentPickerStore.state.candidates.isNotEmpty() && store.state.equipmentLinks.canEdit }
        onNodeWithTag(testTag = "user_equipments_link").assertDoesNotExist()
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "user_equipments_link").performScrollTo().performClick()
        waitUntil { equipmentPickerStore.state.open }
        onNodeWithTag(testTag = "equipment_row_0").performClick()
        waitUntil { equipmentPickerStore.state.picked.isNotEmpty() }
        onNode(matcher = hasTestTag(testTag = "action_save") and hasAnyAncestor(matcher = hasTestTag(testTag = "equipment_picker"))).performClick()
        waitUntil { !equipmentPickerStore.state.open && store.state.equipments.isNotEmpty() }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val equipments = useCases.equipmentUserUseCases.observeEquipmentsOfUser(userUuid = FakeData.user.uuid).first { it.isNotEmpty() }
        assertEquals(expected = listOf(element = FakeData.equipment), actual = equipments)
    }

    /** Verifies that canceling after unlinking a building and an equipment keeps them linked, and that saving after only unlinking them deletes the building user and the equipment user and leaves the unchanged user as stored. */
    @Test
    fun linksOnlyEditLeavesUserUnchanged() = runUnitTest {
        val useCases = storedUserUseCases()
        useCases.buildingUseCases.upsertBuilding(building = FakeData.building)
        useCases.buildingUserUseCases.upsertBuildingUser(buildingUser = FakeData.buildingUser)
        useCases.equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)
        useCases.equipmentUserUseCases.upsertEquipmentUser(equipmentUser = FakeData.equipmentUser)
        val store = userStore(useCases = useCases)
        val stored = useCases.userUseCases.observeUser(uuid = FakeData.user.uuid).first { it != null }

        store.stateFlow.first { it.savedUser != null && it.buildings.isNotEmpty() && it.equipments.isNotEmpty() }
        store.send(action = UserDetailScreenAction.Edit)
        store.send(action = UserDetailScreenAction.RemoveBuilding(buildingUuid = FakeData.building.uuid))
        store.send(action = UserDetailScreenAction.RemoveEquipment(equipmentUuid = FakeData.equipment.uuid))
        assertTrue(actual = store.state.buildings.isEmpty() && store.state.equipments.isEmpty())
        store.send(action = UserDetailScreenAction.Cancel)
        val canceled = store.stateFlow.first { !it.editing }
        assertEquals(expected = listOf(element = Link(uuid = FakeData.building.uuid, name = FakeData.building.name)), actual = canceled.buildings)
        assertEquals(expected = listOf(element = Link(uuid = FakeData.equipment.uuid, name = FakeData.equipment.name)), actual = canceled.equipments)

        store.send(action = UserDetailScreenAction.Edit)
        store.send(action = UserDetailScreenAction.RemoveBuilding(buildingUuid = FakeData.building.uuid))
        store.send(action = UserDetailScreenAction.RemoveEquipment(equipmentUuid = FakeData.equipment.uuid))
        store.send(action = UserDetailScreenAction.Save)
        store.stateFlow.first { !it.editing }

        assertTrue(actual = useCases.buildingUserUseCases.observeBuildingsOfUser(userUuid = FakeData.user.uuid).first { it.isEmpty() }.isEmpty())
        assertTrue(actual = useCases.equipmentUserUseCases.observeEquipmentsOfUser(userUuid = FakeData.user.uuid).first { it.isEmpty() }.isEmpty())
        assertEquals(expected = stored, actual = useCases.userUseCases.observeUser(uuid = FakeData.user.uuid).first())
    }

    /** Verifies that the link permissions follow what the current account can do: an admin can edit the links, a user with only read permission can only read them, and they can't be read while their client feature flags are off. */
    @Test
    fun linkPermissions() = runUnitTest {
        val admin = userStore(useCases = storedUserUseCases()).stateFlow.first { it.userWritable }
        assertTrue(actual = admin.let { it.buildingLinks == LinkPermissions(canRead = true, canEdit = true) && it.equipmentLinks == LinkPermissions(canRead = true, canEdit = true) })

        val reader = userStore(useCases = storedUserUseCases(credentials = FakeData.credentials)).stateFlow.first { it.buildingLinks.canRead && it.equipmentLinks.canRead }
        assertFalse(actual = reader.userWritable || reader.buildingLinks.canEdit || reader.equipmentLinks.canEdit)

        ClientFlags.set { it.copy(buildingUsers = false, equipmentUsers = false) }
        val disabled = userStore(useCases = storedUserUseCases()).stateFlow.first { it.userWritable }
        assertTrue(actual = disabled.let { it.buildingLinks == LinkPermissions() && it.equipmentLinks == LinkPermissions() })
    }

    /** Verifies that a link section starts expanded, and that its expand button and its header row each collapse and expand its linked entities. */
    @Test
    fun linkSectionCollapsesAndExpands() = runUITest {
        val useCases = storedUserUseCases()
        useCases.buildingUseCases.upsertBuilding(building = FakeData.building)
        useCases.buildingUserUseCases.upsertBuildingUser(buildingUser = FakeData.buildingUser)
        val [store] = setUserDetailScreen(useCases = useCases)

        waitUntil { store.state.buildings.isNotEmpty() && store.state.buildingLinks.canRead }
        onNodeWithTag(testTag = "user_buildings_${FakeData.building.uuid}").assertExists()

        onNodeWithTag(testTag = "user_buildings_expand").performScrollTo().performClick()
        onNodeWithTag(testTag = "user_buildings_${FakeData.building.uuid}").assertDoesNotExist()
        onNodeWithTag(testTag = "user_buildings_expand").performScrollTo().performClick()
        onNodeWithTag(testTag = "user_buildings_${FakeData.building.uuid}").assertExists()

        onNodeWithTag(testTag = "user_buildings_header").performScrollTo().performClick()
        onNodeWithTag(testTag = "user_buildings_${FakeData.building.uuid}").assertDoesNotExist()
        onNodeWithTag(testTag = "user_buildings_header").performScrollTo().performClick()
        onNodeWithTag(testTag = "user_buildings_${FakeData.building.uuid}").assertExists()
    }

    /** Verifies that the account section has no expand button, and that clicking its header row keeps the account shown. */
    @Test
    fun accountSectionDoesNotCollapse() = runUITest {
        val [store, _] = setUserDetailScreen(useCases = storedUserUseCases())

        waitUntil { store.state.item != null && store.state.account != null && store.state.accountReadable }
        onNodeWithTag(testTag = "user_account_${FakeData.user.uuid}").assertExists()
        onNodeWithTag(testTag = "user_account_expand").assertDoesNotExist()

        onNodeWithTag(testTag = "user_account_header").performScrollTo().performClick()
        onNodeWithTag(testTag = "user_account_${FakeData.user.uuid}").assertExists()
    }

    /** Verifies that the metadata section starts collapsed, and that its expand button and its header row each expand and collapse its entries. */
    @Test
    fun metadataSectionExpandsAndCollapses() = runUITest {
        val [store] = setUserDetailScreen(useCases = storedUserUseCases())

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "section_metadata").assertExists()
        onNodeWithText(text = FakeData.user.uuid.toString()).assertDoesNotExist()

        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        onNodeWithText(text = FakeData.user.uuid.toString()).assertExists()
        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        onNodeWithText(text = FakeData.user.uuid.toString()).assertDoesNotExist()

        onNodeWithTag(testTag = "section_metadata_header").performScrollTo().performClick()
        onNodeWithText(text = FakeData.user.uuid.toString()).assertExists()
        onNodeWithTag(testTag = "section_metadata_header").performScrollTo().performClick()
        onNodeWithText(text = FakeData.user.uuid.toString()).assertDoesNotExist()
    }

    /** Verifies that the action changing the account password prints without the password. */
    @Test
    fun changeAccountPasswordMasksThePassword() = runUnitTest {
        assertFalse(actual = UserDetailScreenAction.ChangeAccountPassword(password = "secret_password").toString().contains(other = "secret_password"))
    }
}
