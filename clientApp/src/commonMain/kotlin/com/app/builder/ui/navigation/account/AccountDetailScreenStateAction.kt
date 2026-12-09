package com.app.builder.ui.navigation.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.domain.Account
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.User
import com.app.builder.ui.component.button.PermissionItem

/** Actions supported by the Account Detail Screen. */
sealed interface AccountDetailScreenAction {
    /**
     * Updates the account's username.
     *
     * @param username The new username value.
     */
    data class ChangeUsername(val username: String): AccountDetailScreenAction
    /**
     * Updates the password a new account is created with.
     *
     * @param password The new password value.
     */
    data class ChangePassword(val password: String): AccountDetailScreenAction
    /**
     * Updates the account permission granted to a single entity.
     *
     * @param permission Permission item with its updated read/write flags.
     */
    data class TogglePermission(val permission: PermissionItem): AccountDetailScreenAction
    /** Start editing the account. */
    data object Edit: AccountDetailScreenAction
    /** Save the edited account, creating it when it is new, and stop editing it. */
    data object Save: AccountDetailScreenAction
    /** Discard the edits, then reload the stored account and stop editing it, or leave the screen when the account is new. */
    data object Cancel: AccountDetailScreenAction
    /** Disable the account. */
    data object Delete: AccountDetailScreenAction
    /** Activate the disabled account again. */
    data object Restore: AccountDetailScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: AccountDetailScreenAction
}

/**
 * State of the Account Detail Screen.
 *
 * @property user The user the account belongs to, or `null` while it's still loading.
 * @property account The account being viewed or edited, a draft while creating one, or `null` while it's still loading or when the user has none.
 * @property savedAccount The stored account, or `null` while it's still loading or when the account is new.
 * @property accountWritable Whether the current user can create and edit accounts.
 * @property userReadable Whether the users client feature flag is on and the current user can read users, which shows the link to the user.
 * @property editing Whether the account is being edited, which stops it from following the stored account.
 * @property new Whether the account is new and not stored yet.
 * @property password Password a new account is created with.
 * @property message Translation key of the message shown to the user, or null when there is nothing to report.
 * @property messageArgs Arguments the message is formatted with.
 */
data class AccountDetailScreenState(
    val user: User? = null,
    val account: Account? = null,
    val savedAccount: Account? = null,
    val accountWritable: Boolean = false,
    val userReadable: Boolean = false,
    val editing: Boolean = false,
    val new: Boolean = false,
    val password: String = "",
    val message: String? = null,
    val messageArgs: ImmutableList<String> = persistentListOf(),
)

/**
 * Converts this account's permissions into one permission item per [PermissionType].
 *
 * @return Permission items in [PermissionType] order.
 */
internal fun Account.toPermissionItems(): ImmutableList<PermissionItem> = PermissionType.entries.map {
    PermissionItem(
        id = it.name,
        name = "permission_${it.name.lowercase()}",
        read = hasPermission(permissionType = it, permission = Permission.READ),
        write = hasPermission(permissionType = it, permission = Permission.WRITE)
    )
}.toPersistentList()
