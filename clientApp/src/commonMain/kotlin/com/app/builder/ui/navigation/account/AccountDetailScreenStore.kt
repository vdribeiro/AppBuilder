package com.app.builder.ui.navigation.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.Account
import com.app.builder.domain.PasswordFailure
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.RegistrationForm
import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.authentication.PasswordResult
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.toEnumOrNull
import com.app.builder.ui.component.button.PermissionItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the Account Detail Screen, observing the account of a user and the user it belongs to while viewing it, and applying, saving and discarding edits while editing it.
 *
 * @param state Initial Account Detail Screen state.
 * @property router The router used for navigation.
 * @property userUseCases Use cases used to observe the user the account belongs to.
 * @property accountUseCases Use cases used to observe, create and update the account.
 * @property authenticationUseCases Use cases used to observe the current user's account permissions.
 * @property userUuid UUID of the user whose account is displayed.
 * @property new Whether the account is new and not stored yet, starting it in edit mode.
 */
class AccountDetailScreenStore(
    state: AccountDetailScreenState,
    private val router: Router,
    private val userUseCases: UserUseCases,
    private val accountUseCases: AccountUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val userUuid: String,
    private val new: Boolean = false
): Store<AccountDetailScreenState, AccountDetailScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Starts a [new] account as a draft in edit mode, then observes whether the current user can edit accounts and read users, the user with [userUuid] and its account, ignoring the changes to the account while it's being edited.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = userUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid user uuid")
            return@launch
        }

        if (new) updateState { it.copy(account = Account(userUuid = uuid), editing = true, new = true) }

        combine(
            flow = authenticationUseCases.observeCurrentAccount(),
            flow2 = ClientFlags.flow
        ) { account, flags -> account to flags }.observe(id = "current_account") { [account, flags] ->
            val accountWritable = account?.hasPermission(permissionType = PermissionType.ACCOUNT, permission = Permission.WRITE) ?: false
            val userReadable = flags.users && account?.hasPermission(permissionType = PermissionType.USER, permission = Permission.READ) ?: false
            updateState { it.copy(accountWritable = accountWritable, userReadable = userReadable) }
        }

        userUseCases.observeUser(uuid = uuid).observe(id = "user") { user ->
            updateState { it.copy(user = user) }
        }

        accountUseCases.observeAccount(userUuid = uuid).observe(id = "account") { account ->
            updateState { if (it.editing) it.copy(savedAccount = account) else it.copy(account = account, savedAccount = account) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: AccountDetailScreenState, action: AccountDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is AccountDetailScreenAction.ChangeUsername -> updateState { it.copy(account = it.account?.copy(username = action.username)) }
            is AccountDetailScreenAction.ChangePassword -> updateState { it.copy(password = action.password) }
            is AccountDetailScreenAction.TogglePermission -> updateState { it.copy(account = it.account?.withPermission(permission = action.permission)) }
            AccountDetailScreenAction.Edit -> updateState { it.copy(editing = true) }
            AccountDetailScreenAction.Save -> save(state = state)
            AccountDetailScreenAction.Cancel -> cancel(state = state)
            AccountDetailScreenAction.Delete -> setDisabled(state = state, disabled = true)
            AccountDetailScreenAction.Restore -> setDisabled(state = state, disabled = false)
            AccountDetailScreenAction.DismissMessage -> updateState { it.copy(message = null, messageArgs = persistentListOf()) }
        }
    }

    /**
     * Creates the account when the user has none stored, or updates it when it changed, and stops editing.
     * Both need a connection, so the screen stays in edit mode with a message when either fails.
     *
     * @param state Account Detail Screen state at the time the save was requested.
     * @return The [Job] representing this execution.
     */
    private fun save(state: AccountDetailScreenState): Job = launch(id = "save") {
        val account = state.account ?: return@launch
        if (!state.accountWritable) return@launch

        val saved = when {
            state.savedAccount == null -> {
                val user = state.user ?: return@launch
                val registrationForm = RegistrationForm(user = user, account = account.copy(modifiedAt = now()), password = state.password)
                when (val result = accountUseCases.createAccount(registrationForm = registrationForm)) {
                    is PasswordResult.Success -> result.data
                    else -> {
                        val message = result.toMessage() ?: (UNABLE_TO_SAVE to persistentListOf())
                        updateState { it.copy(message = message.first, messageArgs = message.second) }
                        return@launch
                    }
                }
            }

            account != state.savedAccount -> accountUseCases.updateAccount(account = account.copy(modifiedAt = now())) ?: run {
                updateState { it.copy(message = UNABLE_TO_SAVE, messageArgs = persistentListOf()) }
                return@launch
            }

            else -> state.savedAccount
        }
        updateState { it.copy(account = saved, savedAccount = saved, editing = false, new = false, password = "") }
    }

    /**
     * Discards the edits, then reloads the stored account and stops editing it, or leaves the screen when the account is new.
     *
     * @param state Account Detail Screen state at the time the cancel was requested.
     * @return The [Job] representing this execution.
     */
    private fun cancel(state: AccountDetailScreenState): Job = launch(id = "cancel") {
        if (state.new) {
            router.back()
            return@launch
        }
        updateState { it.copy(account = state.savedAccount, editing = false, password = "") }
    }

    /**
     * Disables the stored account by setting its deletion time, or activates it again by clearing it, and keeps viewing it.
     * It needs a connection, so a message is shown when it fails.
     *
     * @param state Account Detail Screen state at the time the change was requested.
     * @param disabled Whether the account is disabled.
     * @return The [Job] representing this execution.
     */
    private fun setDisabled(state: AccountDetailScreenState, disabled: Boolean): Job = launch(id = "setDisabled") {
        val account = state.savedAccount ?: return@launch
        val now = now()
        val saved = accountUseCases.updateAccount(account = account.copy(deletedAt = now.takeIf { disabled }, modifiedAt = now)) ?: run {
            updateState { it.copy(message = UNABLE_TO_SAVE, messageArgs = persistentListOf()) }
            return@launch
        }
        updateState { it.copy(account = saved, savedAccount = saved) }
    }

    /**
     * Applies the toggled [permission] item to this account's permissions, removing the permission type when it has neither read nor write access.
     *
     * @param permission The toggled permission item, identified by its [PermissionType] name.
     * @return This account with the updated permissions, or unchanged if the item doesn't match a known [PermissionType].
     */
    private fun Account.withPermission(permission: PermissionItem): Account {
        val permissionType = permission.id.toEnumOrNull<PermissionType>() ?: return this
        val permissions = when {
            permission.write -> permissions + (permissionType to Permission.WRITE)
            permission.read -> permissions + (permissionType to Permission.READ)
            else -> permissions - permissionType
        }
        return copy(permissions = permissions)
    }

    companion object {
        private const val TAG = "AccountDetailScreenStore"

        /** Translation key of the message shown when the account could not be created or updated. */
        private const val UNABLE_TO_SAVE = "account_unable_to_save"
    }
}

/**
 * Maps an account creation result to the translation key of the message telling the user why the password was refused, and the arguments it is formatted with.
 *
 * @receiver The result of the account creation.
 * @return The translation key and its arguments, or `null` when the password wasn't the problem.
 */
private fun PasswordResult<Account>.toMessage(): Pair<String, ImmutableList<String>>? = when (this) {
    is PasswordResult.Success, PasswordResult.Failed -> null
    PasswordResult.SessionEnded -> "password_session_ended" to persistentListOf()
    is PasswordResult.Refused -> when (val failure = failure) {
        is PasswordFailure.TooShort -> "password_too_short" to persistentListOf(failure.minLength.toString())
        PasswordFailure.TooLong -> "password_too_long" to persistentListOf()
        is PasswordFailure.WrongPassword -> when (failure.remainingAttempts) {
            1 -> "password_wrong_last" to persistentListOf()
            else -> "password_wrong" to persistentListOf(failure.remainingAttempts.toString())
        }
    }
}
