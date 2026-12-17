package com.app.builder.domain.gateway.account

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType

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

/**
 * Emits the values of the flow built by [block], building it again each time the permissions of this account change.
 *
 * @param T The type of the emitted values.
 * @param block Builds the flow to collect, for the permissions the account has at that moment.
 * @return The values of the flow built last.
 */
internal fun <T> StateFlow<Account>.flatMapPermissions(block: () -> Flow<T>): Flow<T> =
    map { it.permissions }
        .distinctUntilChanged()
        .flatMapLatest { block() }
