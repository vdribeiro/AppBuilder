package com.app.builder.ui.navigation.account

import kotlinx.coroutines.Job
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.component.account.withPermission
import com.app.builder.ui.store.Store

/**
 * Store backing the Account Screen, observing the account of a user and the user it belongs to while viewing it, and applying, saving and discarding edits while editing it.
 *
 * @param state Initial Account Screen state.
 * @property userUseCases Use cases used to observe the user the account belongs to.
 * @property accountUseCases Use cases used to observe and update the account.
 * @property authenticationUseCases Use cases used to observe the current user's account permissions.
 * @property userUuid UUID of the user whose account is displayed.
 */
class AccountScreenStore(
    state: AccountScreenState,
    private val userUseCases: UserUseCases,
    private val accountUseCases: AccountUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val userUuid: String
): Store<AccountScreenState, AccountScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Observes whether the current user can edit accounts and owns the account, the user with [userUuid] and its account, ignoring the changes to the account while it's being edited.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = userUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid user uuid")
            return@launch
        }

        authenticationUseCases.observeCurrentAccount().observe(id = "current_account") { account ->
            val accountWritable = account?.hasPermission(permissionType = PermissionType.ACCOUNT, permission = Permission.WRITE) ?: false
            updateState { it.copy(accountWritable = accountWritable, own = account?.userUuid == uuid) }
        }

        userUseCases.observeUser(uuid = uuid).observe(id = "user") { user ->
            updateState { it.copy(user = user) }
        }

        accountUseCases.observeAccount(userUuid = uuid).observe(id = "account") { account ->
            updateState { if (it.editing) it.copy(savedAccount = account) else it.copy(account = account, savedAccount = account) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: AccountScreenState, action: AccountScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is AccountScreenAction.ChangeUsername -> updateState { it.copy(account = it.account?.copy(username = action.username)) }
            is AccountScreenAction.TogglePermission -> if (!state.own) updateState { current ->
                current.copy(account = current.account?.let { it.copy(permissions = it.permissions.withPermission(permission = action.permission)) })
            }

            AccountScreenAction.Edit -> updateState { it.copy(editing = true) }
            AccountScreenAction.Save -> save(state = state)
            AccountScreenAction.Cancel -> updateState { it.copy(account = it.savedAccount, editing = false) }
            AccountScreenAction.Delete -> setDisabled(state = state, disabled = true)
            AccountScreenAction.Restore -> setDisabled(state = state, disabled = false)
            AccountScreenAction.DismissMessage -> updateState { it.copy(message = null) }
        }
    }

    /**
     * Updates the account when it changed, and stops editing.
     * It needs a connection, so the screen stays in edit mode with a message when it fails.
     *
     * @param state Account Screen state at the time the save was requested.
     * @return The [Job] representing this execution.
     */
    private fun save(state: AccountScreenState): Job = launch(id = "save") {
        val account = state.account ?: return@launch
        if (!state.accountWritable) return@launch

        val saved = when {
            account != state.savedAccount -> accountUseCases.updateAccount(account = account.copy(modifiedAt = now())) ?: run {
                updateState { it.copy(message = "account_unable_to_save") }
                return@launch
            }

            else -> account
        }
        updateState { it.copy(account = saved, savedAccount = saved, editing = false) }
    }

    /**
     * Disables the stored account by setting its deletion time, or activates it again by clearing it, and keeps viewing it. The current user's own account is left as it is.
     * It needs a connection, so a message is shown when it fails.
     *
     * @param state Account Screen state at the time the change was requested.
     * @param disabled Whether the account is disabled.
     * @return The [Job] representing this execution.
     */
    private fun setDisabled(state: AccountScreenState, disabled: Boolean): Job = launch(id = "setDisabled") {
        val account = state.savedAccount ?: return@launch
        if (state.own) return@launch
        val now = now()
        val saved = accountUseCases.updateAccount(account = account.copy(deletedAt = now.takeIf { disabled }, modifiedAt = now)) ?: run {
            updateState { it.copy(message = "account_unable_to_save") }
            return@launch
        }
        updateState { it.copy(account = saved, savedAccount = saved) }
    }

    companion object {
        private const val TAG = "AccountScreenStore"
    }
}
