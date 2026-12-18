package com.app.builder.ui.feature.account

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.Permissions
import com.app.builder.toEnumOrNull

/**
 * The account a user is given when it is saved.
 *
 * @property username The login username of the account.
 * @property password The password the account is created with.
 * @property permissions The permissions granted to the account by permission type.
 * @property preferredRoleUuid The UUID of the role selected last, or `null` when none was selected. When several roles have the same [permissions], this is the one shown.
 */
data class AccountForm(
    val username: String = "",
    val password: String = "",
    val permissions: Permissions = emptyMap(),
    val preferredRoleUuid: Uuid? = null,
) {
    /**
     * Returns a string representation of the form with the password masked.
     *
     * @return A sanitized string excluding the raw password value.
     */
    override fun toString(): String = "AccountForm(username=$username, password=********, permissions=$permissions, preferredRoleUuid=$preferredRoleUuid)"
}

/**
 * Converts these permissions into the items of the permission matrix: one permission item per [PermissionType], each with one action item per action the type has.
 * An action item has one checkbox for each scope the action can be granted in. An action granted in [PermissionScope.ALL] has both checkboxes checked.
 *
 * @return Permission items in [PermissionType] order, with their actions in [PermissionAction] order.
 */
internal fun Permissions.toPermissionItems(): ImmutableList<PermissionItem> = PermissionType.entries.map { permissionType ->
    PermissionItem(
        id = permissionType.name,
        name = "permission_${permissionType.name.lowercase()}",
        actions = permissionType.actions.entries.sortedBy { it.key }.map { [action, scopes] ->
            val scope = this[permissionType]?.get(key = action)
            PermissionActionItem(
                id = action.name,
                name = "permission_action_${action.name.lowercase()}",
                mine = (scope != null).takeIf { PermissionScope.MINE in scopes },
                all = (scope == PermissionScope.ALL).takeIf { PermissionScope.ALL in scopes }
            )
        }.toPersistentList()
    )
}.toPersistentList()

/**
 * Applies an edited [permission] item to these permissions. For each of its actions, the every row checkbox checked grants [PermissionScope.ALL], only the own rows checkbox checked grants [PermissionScope.MINE], and neither checked removes the action.
 * The permission type is removed when it has no action left.
 *
 * @param permission The edited permission item, identified by its [PermissionType] name.
 * @return The updated permissions, or these unchanged if the item doesn't match a known [PermissionType].
 */
internal fun Permissions.withPermission(permission: PermissionItem): Permissions {
    val permissionType = permission.id.toEnumOrNull<PermissionType>() ?: return this
    val actions = permission.actions.mapNotNull { item ->
        val action = item.id.toEnumOrNull<PermissionAction>() ?: return@mapNotNull null
        when {
            item.all == true -> action to PermissionScope.ALL
            item.mine == true -> action to PermissionScope.MINE
            else -> null
        }
    }.toMap()
    return if (actions.isEmpty()) this - permissionType else this + (permissionType to actions)
}
