package com.app.builder.domain.gateway.account

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.writeAction

/**
 * Validates that the account is granted the [action] on the [permissionType] for a row in the given [scope]. A refusal is logged to telemetry.
 *
 * @param tag The telemetry tag of the caller.
 * @param permissionType The permission type being accessed.
 * @param action The action required.
 * @param scope The scope of the row the action is done on.
 * @return The denial failure if the account lacks the permission, `null` otherwise.
 */
internal fun Account.validatePermission(
    tag: String,
    permissionType: PermissionType,
    action: PermissionAction,
    scope: PermissionScope = PermissionScope.ALL
): Throwable? {
    if (hasPermission(permissionType = permissionType, action = action, scope = scope)) return null

    val throwable = Throwable(message = "User does not have $action $scope permission for $permissionType")
    Telemetry.error(tag = tag, message = "Invalid permissions", throwable = throwable)
    return throwable
}

/**
 * Validates that the account is granted the action needed to write a row. A refusal is logged to telemetry.
 * The action needed (create, edit, delete or restore) is worked out by [writeAction] from the stored row and the row being written.
 *
 * @param tag The telemetry tag of the caller.
 * @param permissionType The permission type of the row.
 * @param stored Whether a row with the same identifier is already stored.
 * @param deleted Whether the row being written is marked as deleted.
 * @param storedDeleted Whether the stored row is marked as deleted.
 * @param mine Whether the row is one of the account's own.
 * @return The denial failure if the account lacks the permission, `null` otherwise.
 */
internal fun Account.validateWrite(
    tag: String,
    permissionType: PermissionType,
    stored: Boolean,
    deleted: Boolean,
    storedDeleted: Boolean = false,
    mine: Boolean = false
): Throwable? = validatePermission(
    tag = tag,
    permissionType = permissionType,
    action = writeAction(permissionType = permissionType, stored = stored, unchanged = false, storedDeleted = storedDeleted, deleted = deleted),
    scope = if (mine) PermissionScope.MINE else PermissionScope.ALL
)

/**
 * Validates that the account is granted at least one of the [actions] on the [permissionType], in any scope. A refusal is logged to telemetry.
 *
 * @param tag The telemetry tag of the caller.
 * @param permissionType The permission type being accessed.
 * @param actions The actions to check. One granted action is enough.
 * @return The denial failure if the account is granted none of the actions, `null` otherwise.
 */
internal fun Account.validateAnyPermission(
    tag: String,
    permissionType: PermissionType,
    actions: Set<PermissionAction> = setOf(PermissionAction.CREATE, PermissionAction.EDIT, PermissionAction.DELETE)
): Throwable? {
    if (actions.any { hasPermission(permissionType = permissionType, action = it, scope = PermissionScope.MINE) }) return null

    val throwable = Throwable(message = "User does not have any of the $actions permissions for $permissionType")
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

/**
 * Filters the rows down to the account's own rows. A row is kept when its unique identifier is in the list emitted by [mine].
 *
 * @param T The type of the rows.
 * @param mine The unique identifiers of the account's own rows, or `null` to keep every row.
 * @param uuidOf Returns the unique identifier of a row.
 * @return The filtered rows.
 */
internal fun <T> Flow<List<T>>.filterMine(mine: Flow<List<Uuid>>?, uuidOf: (T) -> Uuid): Flow<List<T>> = when (mine) {
    null -> this
    else -> combine(flow = mine) { rows, uuids ->
        val own = uuids.toSet()
        rows.filter { uuidOf(it) in own }
    }
}
