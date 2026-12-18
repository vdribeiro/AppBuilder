package com.app.builder.ui.navigation.account

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.domain.account.Account
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier
import com.app.builder.domain.role.Role
import com.app.builder.ui.feature.account.AccountItem
import com.app.builder.ui.feature.account.PermissionItem
import com.app.builder.ui.feature.account.RoleForm
import com.app.builder.ui.feature.account.matching
import com.app.builder.ui.feature.account.named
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
     * Gives the account the permissions of a role.
     *
     * @param roleUuid The UUID of the role, as text.
     */
    data class SelectRole(val roleUuid: String): AccountScreenAction
    /** Opens the dialog to save the account's permissions as a role. The dialog starts with the name and description of the role that matches the permissions, when there is one. */
    data object OpenRoleSaveDialog: AccountScreenAction
    /**
     * Updates the name in the role save dialog.
     *
     * @param name The new name value.
     */
    data class ChangeRoleName(val name: String): AccountScreenAction
    /**
     * Updates the description in the role save dialog.
     *
     * @param description The new description value.
     */
    data class ChangeRoleDescription(val description: String): AccountScreenAction
    /** Closes the role save dialog without saving a role. */
    data object DismissRoleSaveDialog: AccountScreenAction
    /** Saves the account's permissions as a role with the name typed in the role save dialog. A role that already has that name is overwritten. */
    data object SaveRole: AccountScreenAction
    /** Opens the confirmation to delete the role that matches the account's permissions. */
    data object OpenRoleDeleteDialog: AccountScreenAction
    /** Closes the confirmation of the role deletion without deleting it. */
    data object DismissRoleDeleteDialog: AccountScreenAction
    /** Deletes the role that matches the account's permissions. */
    data object DeleteRole: AccountScreenAction
    /**
     * Updates whether the account's tag is enough to log in or also needs its PIN.
     *
     * @param tier The new minimum tier.
     */
    data class ChangeTagLoginTier(val tier: TagLoginTier): AccountScreenAction
    /**
     * Switches a login method of the account on or off, leaving the account with at least one.
     *
     * @param loginMethod The login method.
     * @param allowed Whether the account can log in with it.
     */
    data class ToggleLoginMethod(val loginMethod: LoginMethod, val allowed: Boolean): AccountScreenAction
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
    /** Asks to confirm the reset of the account's PIN. */
    data object OpenResetPinDialog: AccountScreenAction
    /** Closes the confirmation of the PIN reset without resetting it. */
    data object DismissResetPinDialog: AccountScreenAction
    /** Replace the account's PIN with a temporary one, which is shown once it is set. */
    data object ResetPin: AccountScreenAction
    /** Stops showing the temporary PIN, which cannot be shown again. */
    data object DismissTemporaryPin: AccountScreenAction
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
 * @property own Whether the account belongs to the current user, whose permissions, login methods, minimum tag login tier and disabled state cannot be changed.
 * @property editing Whether the account is being edited, which stops it from following the stored account.
 * @property roles The roles that are not deleted, sorted by name.
 * @property preferredRoleUuid The UUID of the role selected or saved last, or `null` when there is none. When several roles have the account's permissions, this is the one shown.
 * @property roleSaveDialog The name and description typed in the role save dialog, or `null` while the dialog is closed.
 * @property roleDeleteDialogOpen Whether the confirmation of the role deletion is shown.
 * @property resetPasswordDialogOpen Whether the confirmation of the password reset is shown.
 * @property resettingPassword Whether the password reset is in flight.
 * @property temporaryPassword The temporary password set by the last password reset, shown until it is dismissed, or `null` when there is none to show.
 * @property resetPinDialogOpen Whether the confirmation of the PIN reset is shown.
 * @property resettingPin Whether the PIN reset is in flight.
 * @property temporaryPin The temporary PIN set by the last PIN reset, shown until it is dismissed, or `null` when there is none to show.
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
    val roles: ImmutableList<Role> = persistentListOf(),
    val preferredRoleUuid: Uuid? = null,
    val roleSaveDialog: RoleForm? = null,
    val roleDeleteDialogOpen: Boolean = false,
    val resetPasswordDialogOpen: Boolean = false,
    val resettingPassword: Boolean = false,
    val temporaryPassword: String? = null,
    val resetPinDialogOpen: Boolean = false,
    val resettingPin: Boolean = false,
    val temporaryPin: String? = null,
    val removeTagDialogOpen: Boolean = false,
    val removingTag: Boolean = false,
    val message: String? = null,
) {
    /** The role whose permissions are equal to the account's, or `null` when there is no account or no role matches. */
    val role: Role?
        get() = item?.let { roles.matching(permissions = it.account.permissions, preferred = preferredRoleUuid) }

    /** Whether an existing role already has the name typed in the role save dialog. Saving overwrites that role. */
    val roleNameTaken: Boolean
        get() = roleSaveDialog?.let { roles.named(name = it.name) } != null

    /** The name of another role whose permissions are equal to the account's, or `null` when there is none. The role with the name typed in the role save dialog is not counted. */
    val roleSamePermissions: String?
        get() {
            val form = roleSaveDialog ?: return null
            val permissions = item?.account?.permissions ?: return null
            return roles.filter { it.uuid != roles.named(name = form.name)?.uuid }.matching(permissions = permissions)?.name
        }

    /** Whether the password of the stored account can be reset: the account is active, can log in with its password and belongs to another user, and the current user can edit accounts. */
    val passwordResettable: Boolean
        get() = savedAccount != null && savedAccount.deletedAt == null && LoginMethod.PASSWORD in savedAccount.loginMethods && accountWritable && !own

    /** Whether the PIN of the stored account can be reset: the account is active, has a tag and belongs to another user, and the current user can edit accounts. */
    val pinResettable: Boolean
        get() = savedAccount != null && savedAccount.deletedAt == null && savedAccount.tagCreatedAt != null && accountWritable && !own

    /** Whether the tag of the stored account can be removed: it has one, and the account is the current user's own or the current user can edit accounts. */
    val tagRemovable: Boolean
        get() = savedAccount?.tagCreatedAt != null && (own || accountWritable)

    /**
     * Returns a string representation of the state with the temporary password and the temporary PIN masked.
     *
     * @return A sanitized string excluding the raw temporary password and PIN.
     */
    override fun toString(): String =
        "AccountScreenState(" +
                "user=$user, " +
                "item=$item, " +
                "savedAccount=$savedAccount, " +
                "accountWritable=$accountWritable, " +
                "own=$own, editing=$editing, " +
                "roles=$roles, " +
                "preferredRoleUuid=$preferredRoleUuid, " +
                "roleSaveDialog=$roleSaveDialog, " +
                "roleDeleteDialogOpen=$roleDeleteDialogOpen, " +
                "resetPasswordDialogOpen=$resetPasswordDialogOpen, " +
                "resettingPassword=$resettingPassword, " +
                "temporaryPassword=${temporaryPassword?.let { "********" }}, " +
                "resetPinDialogOpen=$resetPinDialogOpen, " +
                "resettingPin=$resettingPin, " +
                "temporaryPin=${temporaryPin?.let { "********" }}, " +
                "removeTagDialogOpen=$removeTagDialogOpen, " +
                "removingTag=$removingTag, " +
                "message=$message" +
                ")"
}
