package com.app.builder.domain.gateway.account

import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.Account
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType

/**
 * Validates that the account has the given [permission] for the given [permissionType], reporting a denial through telemetry.
 *
 * @param tag The telemetry tag of the caller.
 * @param permissionType The permission type being accessed.
 * @param permission The permission required.
 * @return The denial failure if the account lacks the permission, `null` otherwise.
 */
internal fun Account.validatePermission(tag: String, permissionType: PermissionType, permission: Permission): Throwable? {
    if (hasPermission(permissionType = permissionType, permission = permission)) return null

    val throwable = Throwable(message = "User does not have $permission permission for $permissionType")
    Telemetry.error(tag = tag, message = "Invalid permissions", throwable = throwable)
    return throwable
}
