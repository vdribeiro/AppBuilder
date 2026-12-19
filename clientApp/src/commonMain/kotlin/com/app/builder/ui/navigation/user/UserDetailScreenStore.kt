package com.app.builder.ui.navigation.user

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.account.Account
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.authentication.PasswordResult
import com.app.builder.domain.gateway.buildinguser.BuildingUserUseCases
import com.app.builder.domain.gateway.equipmentuser.EquipmentUserUseCases
import com.app.builder.domain.gateway.role.RoleUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.user.User
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.linkChanges
import com.app.builder.ui.component.link.linkPermissions
import com.app.builder.ui.feature.account.AccountForm
import com.app.builder.ui.feature.account.active
import com.app.builder.ui.feature.account.toMessage
import com.app.builder.ui.feature.account.withPermission
import com.app.builder.ui.feature.user.toUserItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the User Detail Screen, observing the user, its account and its linked buildings and equipments while viewing them, and applying, saving and discarding the edits to the user and its links while editing them.
 *
 * @param state Initial User Detail Screen state.
 * @property router The router used for navigation.
 * @property userUseCases Use cases used to observe and save the user.
 * @property accountUseCases Use cases used to observe the user's account and create the one it is given.
 * @property roleUseCases Use cases used to observe the roles that can be selected in the account dialog.
 * @property buildingUserUseCases Use cases used to observe and save the building users of the user.
 * @property equipmentUserUseCases Use cases used to observe and save the equipment users of the user.
 * @property authenticationUseCases Use cases used to observe the current user's account permissions.
 * @property userUuid UUID of the user being displayed.
 * @property new Whether the user is new and not stored yet, starting it in edit mode.
 */
class UserDetailScreenStore(
    state: UserDetailScreenState,
    private val router: Router,
    private val userUseCases: UserUseCases,
    private val accountUseCases: AccountUseCases,
    private val roleUseCases: RoleUseCases,
    private val buildingUserUseCases: BuildingUserUseCases,
    private val equipmentUserUseCases: EquipmentUserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val userUuid: String,
    private val new: Boolean = false
): Store<UserDetailScreenState, UserDetailScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Starts a [new] user in edit mode, then observes whether the current user can read and create accounts and edit users and what it can do with the user's links, and the user with [userUuid], its account and its linked buildings and equipments, ignoring the changes to the user and its links while they're being edited.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = userUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid user uuid")
            return@launch
        }

        if (new) {
            val item = User(uuid = uuid).toUserItem()
            updateState { it.copy(item = item, editing = true, new = true) }
        }

        combine(
            flow = authenticationUseCases.observeCurrentAccount(),
            flow2 = ClientFlags.flow
        ) { account, flags -> account to flags }.observe(id = "current_account") { [account, flags] ->
            val userWritable = when {
                new -> account?.hasPermission(permissionType = PermissionType.USER, action = PermissionAction.CREATE)
                else -> account?.hasPermission(permissionType = PermissionType.USER, action = PermissionAction.EDIT, scope = if (account.userUuid.toString() == userUuid) PermissionScope.MINE else PermissionScope.ALL)
            } ?: false
            val accountReadable = account != null && (account.userUuid.toString() == userUuid || account.hasPermission(permissionType = PermissionType.ACCOUNT, action = PermissionAction.READ))
            val accountWritable = account?.hasPermission(permissionType = PermissionType.ACCOUNT, action = PermissionAction.CREATE) ?: false
            val buildingLinks = account.linkPermissions(enabled = flags.buildingUsers, linked = PermissionType.BUILDING, owner = PermissionType.BUILDING, action = PermissionAction.LINK_USER)
            val equipmentLinks = account.linkPermissions(enabled = flags.equipmentUsers, linked = PermissionType.EQUIPMENT, owner = PermissionType.EQUIPMENT, action = PermissionAction.LINK_USER)
            updateState {
                it.copy(
                    userWritable = userWritable,
                    accountReadable = accountReadable,
                    accountWritable = accountWritable,
                    buildingLinks = buildingLinks,
                    equipmentLinks = equipmentLinks
                )
            }
        }

        roleUseCases.observeRoles().observe(id = "roles") { roles ->
            updateState { it.copy(roles = roles.active()) }
        }

        userUseCases.observeUser(uuid = uuid).observe(id = "user") { user ->
            val item = user?.toUserItem()
            updateState { if (it.editing) it.copy(savedUser = user) else it.copy(item = item, savedUser = user) }
        }

        accountUseCases.observeAccount(userUuid = uuid).observe(id = "account") { account ->
            updateState { it.copy(account = account) }
        }

        buildingUserUseCases.observeBuildingsOfUser(userUuid = uuid).observe(id = "buildings") { buildings ->
            val saved = buildings.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()
            updateState { it.copy(savedBuildings = saved, buildings = if (it.editing) it.buildings else saved) }
        }

        equipmentUserUseCases.observeEquipmentsOfUser(userUuid = uuid).observe(id = "equipments") { equipments ->
            val saved = equipments.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()
            updateState { it.copy(savedEquipments = saved, equipments = if (it.editing) it.equipments else saved) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: UserDetailScreenState, action: UserDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is UserDetailScreenAction.ChangeName -> updateState { it.edited { user -> user.copy(name = action.name) } }
            is UserDetailScreenAction.SetBuildings -> updateState { it.copy(buildings = action.buildings) }
            is UserDetailScreenAction.RemoveBuilding -> updateState { current ->
                current.copy(buildings = current.buildings.filter { it.uuid != action.buildingUuid }.toImmutableList())
            }

            is UserDetailScreenAction.SetEquipments -> updateState { it.copy(equipments = action.equipments) }
            is UserDetailScreenAction.RemoveEquipment -> updateState { current ->
                current.copy(equipments = current.equipments.filter { it.uuid != action.equipmentUuid }.toImmutableList())
            }

            UserDetailScreenAction.OpenAccountDialog -> updateState { it.copy(accountDialog = it.accountForm ?: AccountForm()) }
            is UserDetailScreenAction.ChangeAccountUsername -> updateState { it.copy(accountDialog = it.accountDialog?.copy(username = action.username)) }
            is UserDetailScreenAction.ChangeAccountPassword -> updateState { it.copy(accountDialog = it.accountDialog?.copy(password = action.password)) }
            is UserDetailScreenAction.SelectAccountRole -> updateState { current ->
                val role = current.roles.firstOrNull { it.uuid.toString() == action.roleUuid }
                if (role == null) current else current.copy(accountDialog = current.accountDialog?.copy(permissions = role.permissions, preferredRoleUuid = role.uuid))
            }

            is UserDetailScreenAction.ToggleAccountPermission -> updateState { current ->
                current.copy(accountDialog = current.accountDialog?.let { it.copy(permissions = it.permissions.withPermission(permission = action.permission)) })
            }

            UserDetailScreenAction.ConfirmAccountDialog -> updateState { it.copy(accountForm = it.accountDialog ?: it.accountForm, accountDialog = null) }
            UserDetailScreenAction.CloseAccountDialog -> updateState { it.copy(accountDialog = null) }
            UserDetailScreenAction.RemoveAccount -> updateState { it.copy(accountForm = null) }
            UserDetailScreenAction.DismissMessage -> updateState { it.copy(message = null, messageArgs = persistentListOf()) }
            UserDetailScreenAction.Edit -> updateState { it.copy(editing = true) }
            UserDetailScreenAction.Save -> save(state = state)
            UserDetailScreenAction.Cancel -> cancel(state = state)
            UserDetailScreenAction.Delete -> delete(state = state)
            UserDetailScreenAction.Restore -> restore(state = state)
        }
    }

    /**
     * Creates the account the user is given, then saves the edited user when it changed and the current user can edit users, saves its building users and equipment users, and stops editing.
     * Creating the account needs a connection, so when it fails nothing is saved and the screen stays in edit mode with a message.
     *
     * @param state User Detail Screen state at the time the save was requested.
     * @return The [Job] representing this execution.
     */
    private fun save(state: UserDetailScreenState): Job = launch(id = "save") {
        val editedUser = state.item?.user ?: return@launch
        val modifiedAt = now()
        val changed = state.userWritable && editedUser != state.savedUser
        val user = if (changed) editedUser.copy(modifiedAt = modifiedAt) else state.savedUser ?: editedUser

        val accountForm = state.accountForm
        if (accountForm != null && state.accountWritable && state.account == null) {
            val registrationForm = RegistrationForm(
                user = user,
                account = Account(userUuid = user.uuid, modifiedAt = modifiedAt, username = accountForm.username, permissions = accountForm.permissions),
                password = accountForm.password
            )
            val result = accountUseCases.createAccount(registrationForm = registrationForm)
            if (result !is PasswordResult.Success) {
                val [message, messageArgs] = result.toMessage(fallback = "account_unable_to_save")
                updateState { it.copy(message = message, messageArgs = messageArgs) }
                return@launch
            }
        }

        if (changed) userUseCases.upsertUser(user = user)
        saveBuildings(state = state, modifiedAt = modifiedAt)
        saveEquipments(state = state, modifiedAt = modifiedAt)

        val item = user.toUserItem()
        updateState { it.copy(item = item, savedUser = user, editing = false, new = false, accountForm = null) }
    }

    /**
     * Upserts a building user for each building in [UserDetailScreenState.buildings] and not in [UserDetailScreenState.savedBuildings], and deletes it for each building in the latter and not in the former.
     *
     * @param state User Detail Screen state at the time the save was requested.
     * @param modifiedAt The modification time of the building users.
     */
    private suspend fun saveBuildings(state: UserDetailScreenState, modifiedAt: Instant) {
        val user = state.item?.user ?: return
        val changes = linkChanges(edited = state.buildings, stored = state.savedBuildings)
        changes.upserted.forEach { link ->
            buildingUserUseCases.upsertBuildingUser(
                buildingUser = BuildingUser(modifiedAt = modifiedAt, buildingUuid = link.uuid, userUuid = user.uuid)
            )
        }
        changes.removed.forEach { link ->
            buildingUserUseCases.upsertBuildingUser(
                buildingUser = BuildingUser(modifiedAt = modifiedAt, deletedAt = modifiedAt, buildingUuid = link.uuid, userUuid = user.uuid)
            )
        }
    }

    /**
     * Upserts an equipment user for each equipment in [UserDetailScreenState.equipments] and not in [UserDetailScreenState.savedEquipments], and deletes it for each equipment in the latter and not in the former.
     *
     * @param state User Detail Screen state at the time the save was requested.
     * @param modifiedAt The modification time of the equipment users.
     */
    private suspend fun saveEquipments(state: UserDetailScreenState, modifiedAt: Instant) {
        val user = state.item?.user ?: return
        val changes = linkChanges(edited = state.equipments, stored = state.savedEquipments)
        changes.upserted.forEach { link ->
            equipmentUserUseCases.upsertEquipmentUser(
                equipmentUser = EquipmentUser(modifiedAt = modifiedAt, equipmentUuid = link.uuid, userUuid = user.uuid)
            )
        }
        changes.removed.forEach { link ->
            equipmentUserUseCases.upsertEquipmentUser(
                equipmentUser = EquipmentUser(modifiedAt = modifiedAt, deletedAt = modifiedAt, equipmentUuid = link.uuid, userUuid = user.uuid)
            )
        }
    }

    /**
     * Discards the edits, then reloads the stored user and its stored linked buildings and equipments and stops editing them, or leaves the screen when the user is new.
     *
     * @param state User Detail Screen state at the time the cancel was requested.
     * @return The [Job] representing this execution.
     */
    private fun cancel(state: UserDetailScreenState): Job = launch(id = "cancel") {
        if (state.new) {
            router.back()
            return@launch
        }
        val item = state.savedUser?.toUserItem()
        updateState { it.copy(item = item, editing = false, buildings = it.savedBuildings, equipments = it.savedEquipments, accountForm = null, accountDialog = null) }
    }

    /**
     * Soft deletes the user by setting its deletion and modification times, then leaves the screen.
     *
     * @param state User Detail Screen state at the time the delete was requested.
     * @return The [Job] representing this execution.
     */
    private fun delete(state: UserDetailScreenState): Job = launch(id = "delete") {
        val now = now()
        val user = state.item?.user?.copy(deletedAt = now, modifiedAt = now)
        user?.let { userUseCases.upsertUser(user = it) }
        router.back()
    }

    /**
     * Clears the deletion of the user, so it is active again, and keeps viewing it.
     *
     * @param state User Detail Screen state at the time the restore was requested.
     * @return The [Job] representing this execution.
     */
    private fun restore(state: UserDetailScreenState): Job = launch(id = "restore") {
        val user = state.item?.user?.copy(deletedAt = null, modifiedAt = now()) ?: return@launch
        userUseCases.upsertUser(user = user)
        val item = user.toUserItem()
        updateState { it.copy(item = item) }
    }

    /**
     * Applies an edit to the user of this state.
     *
     * @param edit Returns the edited user.
     * @return This state with the edited user, or unchanged when it has no user.
     */
    private fun UserDetailScreenState.edited(edit: (User) -> User): UserDetailScreenState = copy(item = item?.let { it.copy(user = edit(it.user)) })

    companion object {
        private const val TAG = "UserDetailScreenStore"
    }
}
