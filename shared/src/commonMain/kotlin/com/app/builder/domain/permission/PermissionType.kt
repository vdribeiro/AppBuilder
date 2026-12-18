package com.app.builder.domain.permission

import kotlinx.serialization.Serializable

/** The kinds of data and features that permissions are granted on. Each one has its own set of actions. */
@Serializable
enum class PermissionType {
    CONFIG,
    DESIGN,
    REGISTRY,
    PUSH,
    TRANSLATION,
    ACCOUNT,
    USER,
    DEVICE_LOCATION,
    NFC,
    TASK,
    TIME_PUNCH,
    FILE,
    EQUIPMENT,
    BUILDING,
    MATERIAL;

    /** The scopes of an action that can only be granted for every row. */
    private val all = setOf(PermissionScope.ALL)

    /** The scopes of an action that can be granted either for the account's own rows only or for every row. */
    private val both = setOf(PermissionScope.MINE, PermissionScope.ALL)

    /** The actions this permission type has, and for each action the scopes it can be granted in. */
    val actions: Map<PermissionAction, Set<PermissionScope>>
        get() = when (this) {
            BUILDING -> mapOf(
                PermissionAction.READ to both,
                PermissionAction.CREATE to all,
                PermissionAction.EDIT to both,
                PermissionAction.DELETE to both,
                PermissionAction.LINK to both,
                PermissionAction.LINK_USER to all,
            )

            EQUIPMENT -> mapOf(
                PermissionAction.READ to both,
                PermissionAction.CREATE to all,
                PermissionAction.EDIT to both,
                PermissionAction.DELETE to both,
                PermissionAction.LINK_USER to all,
            )

            MATERIAL, TASK, ACCOUNT -> mapOf(
                PermissionAction.READ to all,
                PermissionAction.CREATE to all,
                PermissionAction.EDIT to all,
                PermissionAction.DELETE to all,
            )

            TIME_PUNCH -> mapOf(
                PermissionAction.READ to both,
                PermissionAction.CREATE to both,
                PermissionAction.EDIT to both,
                PermissionAction.DELETE to both,
            )

            DEVICE_LOCATION -> mapOf(
                PermissionAction.READ to both,
                PermissionAction.CREATE to setOf(PermissionScope.MINE),
                PermissionAction.DELETE to both,
            )

            REGISTRY -> mapOf(PermissionAction.READ to both)

            USER -> mapOf(
                PermissionAction.READ to all,
                PermissionAction.CREATE to all,
                PermissionAction.EDIT to both,
                PermissionAction.DELETE to all,
            )

            CONFIG, TRANSLATION -> mapOf(
                PermissionAction.READ to all,
                PermissionAction.EDIT to all,
            )

            FILE -> mapOf(
                PermissionAction.READ to all,
                PermissionAction.CREATE to all,
            )

            PUSH -> mapOf(
                PermissionAction.SEND to all,
                PermissionAction.BROADCAST to all,
            )

            NFC, DESIGN -> mapOf(PermissionAction.USE to all)
        }

    /** Permissions that grant every action of this permission type, each in the widest scope the action has. */
    val full: Map<PermissionAction, PermissionScope>
        get() = actions.mapValues { [_, scopes] -> scopes.max() }

    /** The action an account needs to be granted to restore a deleted row of this permission type: [PermissionAction.EDIT], or [PermissionAction.DELETE] when the type has no edit action. */
    val restoreAction: PermissionAction
        get() = if (PermissionAction.EDIT in actions) PermissionAction.EDIT else PermissionAction.DELETE

    /** Permissions that only let an account see this permission type: its [PermissionAction.READ] or [PermissionAction.USE] action in the widest scope it has. Empty for a type that has neither action. */
    val readOnly: Map<PermissionAction, PermissionScope>
        get() = full.filterKeys { it == PermissionAction.READ || it == PermissionAction.USE }
}
