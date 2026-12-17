package com.app.builder.ui.component.link

import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.Permission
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
 * Works out what this account can do with the links to the [linked] entities: it can read them when the links are [enabled] and it can read both the [linked] entities and the [link] entities, and edit them when it can also write the [link] entities.
 *
 * @param enabled Whether the links are enabled.
 * @param linked The permission type of the linked entities.
 * @param link The permission type of the entities linking them.
 * @return The link permissions, none without an account.
 */
fun Account?.linkPermissions(enabled: Boolean, linked: PermissionType, link: PermissionType): LinkPermissions {
    if (this == null || !enabled || !hasPermission(permissionType = linked, permission = Permission.READ)) return LinkPermissions()
    return LinkPermissions(
        canRead = hasPermission(permissionType = link, permission = Permission.READ),
        canEdit = hasPermission(permissionType = link, permission = Permission.WRITE)
    )
}
