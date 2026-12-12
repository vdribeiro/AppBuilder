package com.app.builder.ui.navigation.account

import com.app.builder.domain.Account
import com.app.builder.ui.feature.account.AccountItem
import com.app.builder.ui.feature.account.PermissionItem
import com.app.builder.ui.feature.user.UserItem

/** Actions supported by the Account Screen. */
sealed interface AccountScreenAction {
    /**
     * Updates the account's username.
     *
     * @param username The new username value.
     */
    data class ChangeUsername(val username: String): AccountScreenAction
    /**
     * Updates the account permission granted to a single entity.
     *
     * @param permission Permission item with its updated read/write flags.
     */
    data class TogglePermission(val permission: PermissionItem): AccountScreenAction
    /** Start editing the account. */
    data object Edit: AccountScreenAction
    /** Save the edited account and stop editing it. */
    data object Save: AccountScreenAction
    /** Discard the edits, then reload the stored account and stop editing it. */
    data object Cancel: AccountScreenAction
    /** Disable the account. */
    data object Delete: AccountScreenAction
    /** Activate the disabled account again. */
    data object Restore: AccountScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: AccountScreenAction
}

/**
 * State of the Account Screen.
 *
 * @property user The user the account belongs to, or `null` while it's still loading.
 * @property item The account being viewed or edited, or `null` while it's still loading or when the user has none.
 * @property savedAccount The stored account, or `null` while it's still loading or when the user has none.
 * @property accountWritable Whether the current user can edit accounts.
 * @property own Whether the account belongs to the current user, whose permissions and disabled state cannot be changed.
 * @property editing Whether the account is being edited, which stops it from following the stored account.
 * @property message Translation key of the message shown to the user, or null when there is nothing to report.
 */
data class AccountScreenState(
    val user: UserItem? = null,
    val item: AccountItem? = null,
    val savedAccount: Account? = null,
    val accountWritable: Boolean = false,
    val own: Boolean = false,
    val editing: Boolean = false,
    val message: String? = null,
)
