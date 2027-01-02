package com.app.builder.ui.feature.account

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.core.kotlin.toEnumOrNull
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.Permissions
import com.app.builder.ui.navigation.translationKey

/**
 * The account a user is given when it is saved.
 *
 * @property username The login username of the account.
 * @property password The password the account is created with.
 * @property permissions The permissions granted to the account by permission type.
 * @property preferredRoleUuid The UUID of the role selected last, or `null` when none was selected. When several roles have the same [permissions], this is the one shown.
 */
data class AccountForm(
    val username: String = "",
    val password: String = "",
    val permissions: Permissions = emptyMap(),
    val preferredRoleUuid: Uuid? = null,
) {
    /**
     * Returns a string representation of the form with the password masked.
     *
     * @return A sanitized string excluding the raw password value.
     */
    override fun toString(): String = "AccountForm(username=$username, password=********, permissions=$permissions, preferredRoleUuid=$preferredRoleUuid)"
}

/**
 * The order of the permission types in the permission matrix, grouped by kind: the work data, the people, the device tools and the administration.
 * A [PermissionType] missing from the groups comes last.
 */
private val permissionMatrixOrder: List<PermissionType> = listOf(
    PermissionType.BUILDING,
    PermissionType.EQUIPMENT,
    PermissionType.MATERIAL,
    PermissionType.TASK,
    PermissionType.TIME_PUNCH,
    PermissionType.DEVICE_LOCATION,
    PermissionType.USER,
    PermissionType.ACCOUNT,
    PermissionType.NFC,
    PermissionType.PUSH,
    PermissionType.FILE,
    PermissionType.REGISTRY,
    PermissionType.CONFIG,
    PermissionType.TRANSLATION,
    PermissionType.DESIGN,
    PermissionType.DEVICE_FILE,
).let { ordered -> ordered + (PermissionType.entries - ordered.toSet()) }

/**
 * Converts these permissions into the items of the permission matrix: one permission item per [PermissionType], each with one action item per action the type has.
 * An action item has one checkbox for each scope the action can be granted in. An action granted in [PermissionScope.ALL] has both checkboxes checked.
 *
 * @return Permission items in [permissionMatrixOrder], with their actions in [PermissionAction] order.
 */
internal fun Permissions.toPermissionItems(): ImmutableList<PermissionItem> = permissionMatrixOrder.map { permissionType ->
    PermissionItem(
        id = permissionType.name,
        name = permissionType.translationKey,
        actions = permissionType.actions.entries.sortedBy { it.key }.map { [action, scopes] ->
            val scope = this[permissionType]?.get(key = action)
            PermissionActionItem(
                id = action.name,
                name = action.translationKey,
                mine = (scope != null).takeIf { PermissionScope.MINE in scopes },
                all = (scope == PermissionScope.ALL).takeIf { PermissionScope.ALL in scopes }
            )
        }.toPersistentList()
    )
}.toPersistentList()

/**
 * Applies an edited [permission] item to these permissions. For each of its actions, the every row checkbox checked grants [PermissionScope.ALL], only the own rows checkbox checked grants [PermissionScope.MINE], and neither checked removes the action.
 * The permission type is removed when it has no action left.
 *
 * @param permission The edited permission item, identified by its [PermissionType] name.
 * @return The updated permissions, or these unchanged if the item doesn't match a known [PermissionType].
 */
internal fun Permissions.withPermission(permission: PermissionItem): Permissions {
    val permissionType = permission.id.toEnumOrNull<PermissionType>() ?: return this
    val actions = permission.actions.mapNotNull { item ->
        val action = item.id.toEnumOrNull<PermissionAction>() ?: return@mapNotNull null
        when {
            item.all == true -> action to PermissionScope.ALL
            item.mine == true -> action to PermissionScope.MINE
            else -> null
        }
    }.toMap()
    return if (actions.isEmpty()) this - permissionType else this + (permissionType to actions)
}

/** The translation key of the permission action's label. */
private val PermissionAction.translationKey: String
    get() = when (this) {
        PermissionAction.READ -> "permission_action_read"
        PermissionAction.CREATE -> "permission_action_create"
        PermissionAction.EDIT -> "permission_action_edit"
        PermissionAction.DELETE -> "permission_action_delete"
        PermissionAction.LINK -> "permission_action_link"
        PermissionAction.LINK_USER -> "permission_action_link_user"
        PermissionAction.SEND -> "permission_action_send"
        PermissionAction.BROADCAST -> "permission_action_broadcast"
        PermissionAction.USE -> "permission_action_use"
    }

/**
 * Maps this form to the [Account] it creates. The password is not part of it.
 *
 * @param userUuid The UUID of the user the account belongs to.
 * @param modifiedAt When the account is created.
 * @return The corresponding [Account] instance.
 */
internal fun AccountForm.toAccount(userUuid: Uuid, modifiedAt: Instant): Account = Account(
    userUuid = userUuid,
    modifiedAt = modifiedAt,
    username = username,
    permissions = permissions
)
