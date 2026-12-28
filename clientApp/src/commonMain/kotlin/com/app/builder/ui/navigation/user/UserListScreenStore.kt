package com.app.builder.ui.navigation.user

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import androidx.compose.runtime.snapshotFlow
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.buildinguser.BuildingUserUseCases
import com.app.builder.domain.gateway.equipmentuser.EquipmentUserUseCases
import com.app.builder.domain.gateway.role.RoleUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.feature.user.filtered
import com.app.builder.ui.feature.user.toUserItem
import com.app.builder.ui.feature.user.toUserProperties
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the user list, combining users with the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial user list state.
 * @property router The router used for navigation.
 * @property userUseCases Use cases used to observe users.
 * @property accountUseCases Use cases used to observe and sync the accounts of the users.
 * @property roleUseCases Use cases used to sync the roles of the accounts.
 * @property buildingUserUseCases Use cases used to sync the links between buildings and users.
 * @property equipmentUserUseCases Use cases used to sync the links between equipments and users.
 * @property authenticationUseCases Use cases used to observe the current user.
 */
class UserListScreenStore(
    state: UserListScreenState,
    private val router: Router,
    private val userUseCases: UserUseCases,
    private val accountUseCases: AccountUseCases,
    private val roleUseCases: RoleUseCases,
    private val buildingUserUseCases: BuildingUserUseCases,
    private val equipmentUserUseCases: EquipmentUserUseCases,
    private val authenticationUseCases: AuthenticationUseCases
): Store<UserListScreenState, UserListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: UserListScreenState, action: UserListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is UserListScreenAction.SelectUser -> selectUser(action = action)
            is UserListScreenAction.SelectAccount -> selectAccount(action = action)
            UserListScreenAction.SyncUsers -> syncUsers()
        }
    }

    /**
     * Observes users and their accounts, and keeps the displayed list in sync.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val usersFlow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList())
        val accountsFlow = accountUseCases.observeAccounts().map { accounts -> accounts.associateBy { it.userUuid } }
        val currentUserFlow = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        val actionBarDataFlow = AppFile.userPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow {
            when (val screen = router.backStack.lastOrNull { it is Screen.UserDetail || it is Screen.Account }) {
                is Screen.UserDetail -> screen.uuid
                is Screen.Account -> screen.uuid
                else -> null
            }
        }
            .distinctUntilChanged()
        launch(id = "selectedUser") {
            selectedUuidFlow.collect { uuid -> updateState { it.copy(openUserUuid = uuid, selectedUserUuid = uuid ?: it.selectedUserUuid) } }
        }

        combine(
            flow = usersFlow,
            flow2 = accountsFlow,
            flow3 = actionBarDataFlow,
            flow4 = currentUserFlow,
        ) { users, accounts, actionBarData, currentUser ->
            Triple(first = users, second = accounts, third = actionBarData to currentUser)
        }.mapLatest { [users, accounts, actionBarDataAndCurrentUser] ->
            val [actionBarData, currentUser] = actionBarDataAndCurrentUser
            users.filtered(actionBarData = actionBarData, accounts = accounts, userUuid = currentUser?.uuid)
                .map { it.toUserItem(account = accounts[it.uuid]) }
                .toPersistentList() to actionBarData.visibleProperties.toUserProperties()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterUsers") { [users, visibleProperties] ->
                updateState { it.copy(users = users, visibleProperties = visibleProperties) }
                AppFile.userPreferences.saveCount(count = users.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Navigates to the detail screen of the selected user.
     *
     * @param action Action carrying the UUID of the selected user.
     * @return The [Job] representing this execution.
     */
    private fun selectUser(action: UserListScreenAction.SelectUser): Job = launch(id = "selectUser") {
        router.navigate(screen = Screen.UserDetail(uuid = action.userUuid), option = Router.NavOption.REPLACE_LAST)
    }

    /**
     * Requests a sync of the users, their accounts, the roles and the links of the users, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun syncUsers(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "syncUsers") {
            userUseCases.syncUsers()
            accountUseCases.syncAccounts()
            roleUseCases.syncRoles()
            buildingUserUseCases.syncBuildingUsers()
            equipmentUserUseCases.syncEquipmentUsers()
        }
    }

    /**
     * Navigates to the account screen of the selected user, closing the screens open on top of the list.
     *
     * @param action Action carrying the UUID of the user whose account was selected.
     * @return The [Job] representing this execution.
     */
    private fun selectAccount(action: UserListScreenAction.SelectAccount): Job = launch(id = "selectAccount") {
        router.navigate(screen = Screen.UserList, option = Router.NavOption.POP)
        router.navigate(screen = Screen.Account(uuid = action.userUuid))
    }

    companion object {
        private const val TAG = "UserListScreenStore"
    }
}
