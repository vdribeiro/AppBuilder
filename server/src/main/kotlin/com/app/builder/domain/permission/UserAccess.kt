package com.app.builder.domain.permission

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.grants

/**
 * The authorization state of a user.
 *
 * @property permissions The permissions granted to the user by permission type.
 * @property deletedAt When the account was deleted, or null while it is active.
 */
@Serializable
data class UserAccess(
    val permissions: Map<PermissionType, Permission>,
    val deletedAt: Instant?
) {

    /**
     * Gets the user a list of rows granted by [permissionType] is narrowed to: none when [permissions] grant [Permission.READ] on [permissionType], [userUuid] otherwise.
     *
     * @param userUuid The UUID of the user.
     * @param permissionType The permission type granting access to the rows.
     * @return `null` to list the rows of every user, or [userUuid] to list only the user's own.
     */
    fun ownerFilter(userUuid: Uuid, permissionType: PermissionType): Uuid? =
        userUuid.takeUnless { permissions.grants(permissionType = permissionType, permission = Permission.READ) }
}
