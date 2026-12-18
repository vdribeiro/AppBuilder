package com.app.builder.domain.permission

/** The permissions of an account or a role. For each permission type, it holds the granted actions and the scope each one is granted in. An action that is missing is not granted. */
typealias Permissions = Map<PermissionType, Map<PermissionAction, PermissionScope>>

/** Permissions that grant every action of every permission type, each in the widest scope the action has. */
val fullPermissions: Permissions
    get() = PermissionType.entries.associateWith { it.full }

/**
 * Gets the scope in which these permissions grant an [action] on a [permissionType].
 *
 * @receiver The permissions to check.
 * @param permissionType The permission type to check.
 * @param action The action to check.
 * @return The granted scope, or `null` when the action is not granted.
 */
fun Permissions.scope(permissionType: PermissionType, action: PermissionAction): PermissionScope? = this[permissionType]?.get(action)

/**
 * Checks if these permissions grant an [action] on a [permissionType] for a row in the given [scope].
 * An action granted in [PermissionScope.ALL] is also granted for the rows in [PermissionScope.MINE].
 *
 * @receiver The permissions to check.
 * @param permissionType The permission type to check.
 * @param action The action to check.
 * @param scope The scope of the row the action is done on.
 * @return `true` if the action is granted in the scope, `false` otherwise.
 */
fun Permissions.grants(permissionType: PermissionType, action: PermissionAction, scope: PermissionScope = PermissionScope.ALL): Boolean =
    scope(permissionType = permissionType, action = action)?.let { it >= scope } == true

/**
 * Checks if an account with these permissions can see the screens and data of a [permissionType].
 * It can when [PermissionAction.READ] is granted in any scope. A type that has no read action needs [PermissionAction.USE], and a type that has neither needs any of its actions granted.
 *
 * @receiver The permissions to check.
 * @param permissionType The permission type to check.
 * @return `true` if the permission type can be seen, `false` otherwise.
 */
fun Permissions.shows(permissionType: PermissionType): Boolean {
    val granted = this[permissionType].orEmpty()
    return when {
        PermissionAction.READ in permissionType.actions -> PermissionAction.READ in granted
        PermissionAction.USE in permissionType.actions -> PermissionAction.USE in granted
        else -> granted.isNotEmpty()
    }
}

/**
 * Removes the entries that are not valid: an action that its permission type does not have, and a scope that its action cannot be granted in.
 * A permission type left with no action is removed too.
 *
 * @receiver The permissions to clean.
 * @return The valid permissions.
 */
fun Permissions.granted(): Permissions = mapValues { [permissionType, actions] ->
    actions.filter { [action, scope] -> permissionType.actions[action]?.contains(scope) == true }
}.filterValues { it.isNotEmpty() }

/**
 * Works out which action an account needs to be granted to write a row, by comparing the row being written with the row that is already stored.
 * Writing a row that is not stored yet needs [PermissionAction.CREATE], and so does writing again a row that is stored with the same values.
 * Writing a deleted row over a stored row that is not deleted needs [PermissionAction.DELETE].
 * Writing a row that is not deleted over a stored row that is deleted restores it, and needs the [PermissionType.restoreAction] of the type.
 * Any other change to a stored row needs [PermissionAction.EDIT].
 *
 * @param permissionType The permission type of the row.
 * @param stored Whether a row with the same identifier is already stored.
 * @param unchanged Whether the stored row has the same values as the row being written.
 * @param storedDeleted Whether the stored row is marked as deleted.
 * @param deleted Whether the row being written is marked as deleted.
 * @return The action the write needs.
 */
fun writeAction(permissionType: PermissionType, stored: Boolean, unchanged: Boolean, storedDeleted: Boolean, deleted: Boolean): PermissionAction = when {
    !stored || unchanged -> PermissionAction.CREATE
    deleted && !storedDeleted -> PermissionAction.DELETE
    storedDeleted && !deleted -> permissionType.restoreAction
    else -> PermissionAction.EDIT
}
