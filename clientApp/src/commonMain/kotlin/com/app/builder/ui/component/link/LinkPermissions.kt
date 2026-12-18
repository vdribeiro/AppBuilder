package com.app.builder.ui.component.link

import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType

/**
 * What an account can do with the links of the entity being shown.
 *
 * @property canRead Whether the links can be seen.
 * @property canEdit Whether the links can be added, changed and removed.
 */
data class LinkPermissions(
    val canRead: Boolean = false,
    val canEdit: Boolean = false,
)

/**
 * Works out what this account can do with the links between an [owner] entity and its [linked] entities.
 * The links can be read when they are [enabled] and the account can read both entity types, in any scope. They can be edited when the account is also granted the [action] on the [owner] type.
 *
 * @param enabled Whether the links are enabled.
 * @param linked The permission type of the linked entities.
 * @param owner The permission type the [action] is checked on.
 * @param action The action that allows editing the links.
 * @param mine Whether the [owner] row is one of the account's own, in which case the [action] granted in [PermissionScope.MINE] is enough.
 * @return The link permissions, none without an account.
 */
fun Account?.linkPermissions(
    enabled: Boolean,
    linked: PermissionType,
    owner: PermissionType,
    action: PermissionAction,
    mine: Boolean = false
): LinkPermissions {
    val readable = this != null &&
            enabled &&
            hasPermission(permissionType = linked, action = PermissionAction.READ, scope = PermissionScope.MINE) &&
            hasPermission(permissionType = owner, action = PermissionAction.READ, scope = PermissionScope.MINE)
    if (this == null || !readable) return LinkPermissions()
    return LinkPermissions(
        canRead = true,
        canEdit = hasPermission(permissionType = owner, action = action, scope = if (mine) PermissionScope.MINE else PermissionScope.ALL)
    )
}
