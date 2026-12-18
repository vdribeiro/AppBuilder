package com.app.builder.ui.navigation.user

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.domain.account.Account
import com.app.builder.domain.role.Role
import com.app.builder.domain.user.User
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPermissions
import com.app.builder.ui.feature.account.AccountForm
import com.app.builder.ui.feature.account.PermissionItem
import com.app.builder.ui.feature.user.UserItem

/** Actions supported by the User Detail Screen. */
sealed interface UserDetailScreenAction {
    /**
     * Updates the user's name.
     *
     * @param name The new name value.
     */
    data class ChangeName(val name: String): UserDetailScreenAction
    /**
     * Sets the buildings linked to the edited user.
     *
     * @param buildings The buildings to link.
     */
    data class SetBuildings(val buildings: ImmutableList<Link>): UserDetailScreenAction
    /**
     * Unlinks a building from the edited user.
     *
     * @param buildingUuid The unique identifier of the building.
     */
    data class RemoveBuilding(val buildingUuid: Uuid): UserDetailScreenAction
    /**
     * Sets the equipments linked to the edited user.
     *
     * @param equipments The equipments to link.
     */
    data class SetEquipments(val equipments: ImmutableList<Link>): UserDetailScreenAction
    /**
     * Unlinks an equipment from the edited user.
     *
     * @param equipmentUuid The unique identifier of the equipment.
     */
    data class RemoveEquipment(val equipmentUuid: Uuid): UserDetailScreenAction
    /** Opens the dialog to fill in the account the edited user is given, starting from the one already filled in. */
    data object OpenAccountDialog: UserDetailScreenAction
    /**
     * Gives the account in the account dialog the permissions of a role.
     *
     * @param roleUuid The UUID of the role, as text.
     */
    data class SelectAccountRole(val roleUuid: String): UserDetailScreenAction
    /**
     * Updates the username in the account dialog.
     *
     * @param username The new username value.
     */
    data class ChangeAccountUsername(val username: String): UserDetailScreenAction
    /**
     * Updates the password in the account dialog.
     *
     * @param password The new password value.
     */
    data class ChangeAccountPassword(val password: String): UserDetailScreenAction {
        /**
         * Returns a string representation of the action with the password masked.
         *
         * @return A sanitized string excluding the raw password value.
         */
        override fun toString(): String = "ChangeAccountPassword(password=********)"
    }
    /**
     * Updates the permission granted to a single entity in the account dialog.
     *
     * @param permission Permission item with its updated read/write flags.
     */
    data class ToggleAccountPermission(val permission: PermissionItem): UserDetailScreenAction
    /** Closes the account dialog, keeping what it holds as the account the edited user is given. */
    data object ConfirmAccountDialog: UserDetailScreenAction
    /** Closes the account dialog, discarding what it holds. */
    data object CloseAccountDialog: UserDetailScreenAction
    /** Discards the account the edited user is given. */
    data object RemoveAccount: UserDetailScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: UserDetailScreenAction
    /** Start editing the current user. */
    data object Edit: UserDetailScreenAction
    /** Save the edited user and stop editing it. */
    data object Save: UserDetailScreenAction
    /** Discard the edits, then reload the stored user and stop editing it, or leave the screen when the user is new. */
    data object Cancel: UserDetailScreenAction
    /** Delete the current user. */
    data object Delete: UserDetailScreenAction
    /** Restore the current deleted user. */
    data object Restore: UserDetailScreenAction
}

/**
 * State of the User Detail Screen.
 *
 * @property item User being viewed or edited, or `null` while it's still loading.
 * @property savedUser The stored user, or `null` while it's still loading or when the user is new.
 * @property account The user's stored account, or `null` when it has none or accounts can't be read.
 * @property userWritable Whether the current user can save the user: create it when it is new, and edit it otherwise.
 * @property accountReadable Whether the current user can read the user's account, as its own or by reading accounts, needed to know the user's account isn't active before deleting it.
 * @property accountWritable Whether the current user can create accounts.
 * @property accountForm The account the user is given when it is saved, or `null` when it is given none.
 * @property accountDialog What the open account dialog holds, or `null` while it is closed.
 * @property roles The roles that are not deleted, sorted by name.
 * @property message Translation key of the message shown to the user, or null when there is nothing to report.
 * @property messageArgs Arguments the message is formatted with.
 * @property editing Whether the user is being edited, which stops it from following the stored user.
 * @property new Whether the user is new and not stored yet.
 * @property buildings The buildings linked to the user, including the edits that are not saved yet.
 * @property savedBuildings The buildings linked to the user as stored.
 * @property equipments The equipments linked to the user, including the edits that are not saved yet.
 * @property savedEquipments The equipments linked to the user as stored.
 * @property buildingLinks What the current user can do with the links to the buildings of the user.
 * @property equipmentLinks What the current user can do with the links to the equipments of the user.
 */
data class UserDetailScreenState(
    val item: UserItem? = null,
    val savedUser: User? = null,
    val account: Account? = null,
    val userWritable: Boolean = false,
    val accountReadable: Boolean = false,
    val accountWritable: Boolean = false,
    val accountForm: AccountForm? = null,
    val accountDialog: AccountForm? = null,
    val roles: ImmutableList<Role> = persistentListOf(),
    val message: String? = null,
    val messageArgs: ImmutableList<String> = persistentListOf(),
    val editing: Boolean = false,
    val new: Boolean = false,
    val buildings: ImmutableList<Link> = persistentListOf(),
    val savedBuildings: ImmutableList<Link> = persistentListOf(),
    val equipments: ImmutableList<Link> = persistentListOf(),
    val savedEquipments: ImmutableList<Link> = persistentListOf(),
    val buildingLinks: LinkPermissions = LinkPermissions(),
    val equipmentLinks: LinkPermissions = LinkPermissions(),
)
