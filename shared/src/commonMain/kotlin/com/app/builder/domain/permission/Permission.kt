package com.app.builder.domain.permission

import kotlinx.serialization.Serializable

/** Permission types. */
@Serializable
enum class Permission {
    WRITE,
    READ
}

/**
 * Checks if these permissions grant a given [permission] for a given [permissionType].
 * A [Permission.WRITE] permission also grants [Permission.READ].
 *
 * @receiver The permissions granted by permission type. A permission type that is not listed is not granted.
 * @param permissionType The permission type to check.
 * @param permission The permission to check.
 * @return `true` if the permission is granted, `false` otherwise.
 */
fun Map<PermissionType, Permission>.grants(permissionType: PermissionType, permission: Permission): Boolean = when (this[permissionType]) {
    Permission.WRITE -> true
    Permission.READ -> permission == Permission.READ
    else -> false
}
