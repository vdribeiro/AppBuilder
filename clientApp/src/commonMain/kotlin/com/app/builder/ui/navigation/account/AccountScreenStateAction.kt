package com.app.builder.ui.navigation.account

import com.app.builder.domain.Account
import com.app.builder.domain.TagLoginTier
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
    /**
     * Updates whether the account's tag is enough to log in or also needs its PIN.
     *
     * @param tier The new minimum tier.
     */
    data class ChangeTagLoginTier(val tier: TagLoginTier): AccountScreenAction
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
    /** Asks to confirm the reset of the account's password. */
    data object OpenResetPasswordDialog: AccountScreenAction
    /** Closes the confirmation of the password reset without resetting it. */
    data object DismissResetPasswordDialog: AccountScreenAction
    /** Replace the account's password with a temporary one, which is shown once it is set. */
    data object ResetPassword: AccountScreenAction
    /** Stops showing the temporary password, which cannot be shown again. */
    data object DismissTemporaryPassword: AccountScreenAction
    /** Asks to confirm the removal of the account's tag. */
    data object OpenRemoveTagDialog: AccountScreenAction
    /** Closes the confirmation of the tag removal without removing it. */
    data object DismissRemoveTagDialog: AccountScreenAction
    /** Remove the account's tag, so that it stops logging in. */
    data object RemoveTag: AccountScreenAction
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
 * @property own Whether the account belongs to the current user, whose permissions, minimum tag login tier and disabled state cannot be changed.
 * @property editing Whether the account is being edited, which stops it from following the stored account.
 * @property resetPasswordDialogOpen Whether the confirmation of the password reset is shown.
 * @property resettingPassword Whether the password reset is in flight.
 * @property temporaryPassword The temporary password set by the last password reset, shown until it is dismissed, or `null` when there is none to show.
 * @property removeTagDialogOpen Whether the confirmation of the tag removal is shown.
 * @property removingTag Whether the tag removal is in flight.
 * @property message Translation key of the message shown to the user, or null when there is nothing to report.
 */
data class AccountScreenState(
    val user: UserItem? = null,
    val item: AccountItem? = null,
    val savedAccount: Account? = null,
    val accountWritable: Boolean = false,
    val own: Boolean = false,
    val editing: Boolean = false,
    val resetPasswordDialogOpen: Boolean = false,
    val resettingPassword: Boolean = false,
    val temporaryPassword: String? = null,
    val removeTagDialogOpen: Boolean = false,
    val removingTag: Boolean = false,
    val message: String? = null,
) {
    /** Whether the tag of the stored account can be removed: it has one, and the account is the current user's own or the current user can edit accounts. */
    val tagRemovable: Boolean
        get() = savedAccount?.tagCreatedAt != null && (own || accountWritable)

    /**
     * Returns a string representation of the state with the temporary password masked.
     *
     * @return A sanitized string excluding the raw temporary password.
     */
    override fun toString(): String =
        "AccountScreenState(" +
                "user=$user, " +
                "item=$item, " +
                "savedAccount=$savedAccount, " +
                "accountWritable=$accountWritable, " +
                "own=$own, editing=$editing, " +
                "resetPasswordDialogOpen=$resetPasswordDialogOpen, " +
                "resettingPassword=$resettingPassword, " +
                "temporaryPassword=${temporaryPassword?.let { "********" }}, " +
                "removeTagDialogOpen=$removeTagDialogOpen, " +
                "removingTag=$removingTag, " +
                "message=$message" +
                ")"
}
