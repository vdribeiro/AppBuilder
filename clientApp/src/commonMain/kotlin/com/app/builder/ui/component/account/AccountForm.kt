package com.app.builder.ui.component.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.grants
import com.app.builder.toEnumOrNull
import com.app.builder.ui.component.button.PermissionItem

/**
 * The account a user is given when it is saved.
 *
 * @property username The login username of the account.
 * @property password The password the account is created with.
 * @property permissions The permissions granted to the account by permission type.
 */
data class AccountForm(
    val username: String = "",
    val password: String = "",
    val permissions: Map<PermissionType, Permission> = emptyMap(),
)

/**
 * Converts these permissions into one permission item per [PermissionType].
 *
 * @return Permission items in [PermissionType] order.
 */
internal fun Map<PermissionType, Permission>.toPermissionItems(): ImmutableList<PermissionItem> = PermissionType.entries.map {
    PermissionItem(
        id = it.name,
        name = "permission_${it.name.lowercase()}",
        read = grants(permissionType = it, permission = Permission.READ),
        write = grants(permissionType = it, permission = Permission.WRITE)
    )
}.toPersistentList()

/**
 * Applies the toggled [permission] item to these permissions, removing the permission type when it has neither read nor write access.
 *
 * @param permission The toggled permission item, identified by its [PermissionType] name.
 * @return The updated permissions, or these unchanged if the item doesn't match a known [PermissionType].
 */
internal fun Map<PermissionType, Permission>.withPermission(permission: PermissionItem): Map<PermissionType, Permission> {
    val permissionType = permission.id.toEnumOrNull<PermissionType>() ?: return this
    return when {
        permission.write -> this + (permissionType to Permission.WRITE)
        permission.read -> this + (permissionType to Permission.READ)
        else -> this - permissionType
    }
}
