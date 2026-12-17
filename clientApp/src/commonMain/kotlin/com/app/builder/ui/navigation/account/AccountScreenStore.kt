package com.app.builder.ui.navigation.account

import kotlinx.coroutines.Job
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.account.Account
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.ui.feature.account.AccountItem
import com.app.builder.ui.feature.account.toPermissionItems
import com.app.builder.ui.feature.account.withPermission
import com.app.builder.ui.feature.user.toUserItem
import com.app.builder.ui.store.Store

/**
 * Store backing the Account Screen, observing the account of a user and the user it belongs to while viewing it, and applying, saving and discarding edits while editing it.
 *
 * @param state Initial Account Screen state.
 * @property userUseCases Use cases used to observe the user the account belongs to.
 * @property accountUseCases Use cases used to observe and update the account, reset its password and its PIN, and remove its tag.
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
            updateState { it.copy(user = user?.toUserItem()) }
        }

        accountUseCases.observeAccount(userUuid = uuid).observe(id = "account") { account ->
            updateState { if (it.editing) it.copy(savedAccount = account) else it.withAccount(account = account).copy(savedAccount = account) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: AccountScreenState, action: AccountScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is AccountScreenAction.ChangeUsername -> updateState { it.edited { account -> account.copy(username = action.username) } }
            is AccountScreenAction.TogglePermission -> if (!state.own) updateState { current -> current.edited { account -> account.copy(permissions = account.permissions.withPermission(permission = action.permission)) } }
            is AccountScreenAction.ChangeTagLoginTier -> if (!state.own) updateState { current -> current.edited { account -> account.copy(minTagLoginTier = action.tier) } }
            AccountScreenAction.Edit -> updateState { it.copy(editing = true) }
            AccountScreenAction.Save -> save(state = state)
            AccountScreenAction.Cancel -> updateState { it.withAccount(account = it.savedAccount).copy(editing = false) }
            AccountScreenAction.Delete -> setDisabled(state = state, disabled = true)
            AccountScreenAction.Restore -> setDisabled(state = state, disabled = false)
            is AccountScreenAction.ToggleLoginMethod -> toggleLoginMethod(state = state, loginMethod = action.loginMethod, allowed = action.allowed)
            AccountScreenAction.OpenResetPasswordDialog -> if (state.passwordResettable) updateState { it.copy(resetPasswordDialogOpen = true) }
            AccountScreenAction.DismissResetPasswordDialog -> updateState { it.copy(resetPasswordDialogOpen = false) }
            AccountScreenAction.ResetPassword -> resetPassword(state = state)
            AccountScreenAction.DismissTemporaryPassword -> updateState { it.copy(temporaryPassword = null) }
            AccountScreenAction.OpenResetPinDialog -> if (state.pinResettable) updateState { it.copy(resetPinDialogOpen = true) }
            AccountScreenAction.DismissResetPinDialog -> updateState { it.copy(resetPinDialogOpen = false) }
            AccountScreenAction.ResetPin -> resetPin(state = state)
            AccountScreenAction.DismissTemporaryPin -> updateState { it.copy(temporaryPin = null) }
            AccountScreenAction.OpenRemoveTagDialog -> if (state.tagRemovable) updateState { it.copy(removeTagDialogOpen = true) }
            AccountScreenAction.DismissRemoveTagDialog -> updateState { it.copy(removeTagDialogOpen = false) }
            AccountScreenAction.RemoveTag -> removeTag(state = state)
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
        val account = state.item?.account ?: return@launch
        if (!state.accountWritable) return@launch

        val saved = when {
            account != state.savedAccount -> accountUseCases.updateAccount(account = account.copy(modifiedAt = now())) ?: run {
                updateState { it.copy(message = "account_unable_to_save") }
                return@launch
            }

            else -> account
        }
        updateState { it.withAccount(account = saved).copy(savedAccount = saved, editing = false) }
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
        updateState { it.withAccount(account = saved).copy(savedAccount = saved) }
    }

    /**
     * Replaces the password of the stored account with a temporary one and shows it. The current user's own account is left as it is.
     * It needs a connection, so a message is shown when it fails.
     *
     * @param state Account Screen state at the time the reset was requested.
     * @return The [Job] representing this execution.
     */
    private fun resetPassword(state: AccountScreenState): Job = launch(id = "resetPassword", replace = false) {
        val account = state.savedAccount ?: return@launch
        if (!state.passwordResettable) return@launch
        updateState { it.copy(resetPasswordDialogOpen = false, resettingPassword = true) }
        val temporaryPassword = accountUseCases.resetPassword(userUuid = account.userUuid)
        updateState {
            it.copy(
                resettingPassword = false,
                temporaryPassword = temporaryPassword,
                message = if (temporaryPassword == null) "account_unable_to_reset_password" else null
            )
        }
    }

    /**
     * Replaces the PIN of the stored account with a temporary one and shows it, while [AccountScreenState.pinResettable].
     * It needs a connection, so a message is shown when it fails.
     *
     * @param state Account Screen state at the time the reset was requested.
     * @return The [Job] representing this execution.
     */
    private fun resetPin(state: AccountScreenState): Job = launch(id = "resetPin", replace = false) {
        val account = state.savedAccount ?: return@launch
        if (!state.pinResettable) return@launch
        updateState { it.copy(resetPinDialogOpen = false, resettingPin = true) }
        val temporaryPin = accountUseCases.resetPin(userUuid = account.userUuid)
        updateState {
            it.copy(
                resettingPin = false,
                temporaryPin = temporaryPin,
                message = if (temporaryPin == null) "account_unable_to_reset_pin" else null
            )
        }
    }

    /**
     * Removes the tag of the stored account, which the account then follows once it is synced.
     * It needs a connection, so a message is shown when it fails.
     *
     * @param state Account Screen state at the time the removal was requested.
     * @return The [Job] representing this execution.
     */
    private fun removeTag(state: AccountScreenState): Job = launch(id = "removeTag", replace = false) {
        val account = state.savedAccount ?: return@launch
        if (!state.tagRemovable) return@launch
        updateState { it.copy(removeTagDialogOpen = false, removingTag = true) }
        val removed = accountUseCases.removeTag(userUuid = account.userUuid)
        updateState { it.copy(removingTag = false, message = if (removed) null else "account_unable_to_remove_tag") }
    }

    /**
     * Switches a login method of the account being edited on or off, leaving the account with at least one. The current user's own account is left as it is.
     *
     * @param state Account Screen state at the time the change was requested.
     * @param loginMethod The login method.
     * @param allowed Whether the account can log in with it.
     */
    private fun toggleLoginMethod(state: AccountScreenState, loginMethod: LoginMethod, allowed: Boolean) {
        if (state.own) return
        updateState { current ->
            current.edited { account ->
                val loginMethods = if (allowed) account.loginMethods + loginMethod else account.loginMethods - loginMethod
                if (loginMethods.isEmpty()) account else account.copy(loginMethods = loginMethods)
            }
        }
    }

    /**
     * Applies an edit to the account of this state.
     *
     * @param edit Returns the edited account.
     * @return This state with the edited account, or unchanged when it has no account.
     */
    private fun AccountScreenState.edited(edit: (Account) -> Account): AccountScreenState = item?.let { withAccount(account = edit(it.account)) } ?: this

    /**
     * Sets the account of this state, with its permissions as items.
     *
     * @param account The account, or `null` for none.
     * @return This state with the item of the account.
     */
    private fun AccountScreenState.withAccount(account: Account?): AccountScreenState = copy(
        item = account?.let { AccountItem(account = it, permissions = it.permissions.toPermissionItems()) }
    )

    companion object {
        private const val TAG = "AccountScreenStore"
    }
}
