package com.app.builder.ui.feature.account

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.role.Role

/**
 * The name and the description a role is saved with.
 *
 * @property name The name of the role.
 * @property description The description of the role.
 */
data class RoleForm(
    val name: String = "",
    val description: String = "",
)

/**
 * Converts this role into a role item.
 *
 * @return The role item, identified by the UUID of the role.
 */
internal fun Role.toRoleItem(): RoleItem = RoleItem(id = uuid.toString(), name = name, description = description)

/**
 * Converts these roles into role items.
 *
 * @return The role items, in the order of the roles.
 */
internal fun List<Role>.toRoleItems(): ImmutableList<RoleItem> = map { it.toRoleItem() }.toImmutableList()

/**
 * Keeps the roles that are not deleted, sorted by name.
 *
 * @return The roles that can be selected for an account.
 */
internal fun List<Role>.active(): ImmutableList<Role> = filter { it.deletedAt == null }.sortedBy { it.name.lowercase() }.toImmutableList()

/**
 * Finds the role whose permissions are equal to the given [permissions].
 *
 * @param permissions The permissions to match.
 * @param preferred The UUID of the role to return when several roles match. When it is not one of the matching roles, the first match is returned.
 * @return The matching role, or `null` when no role has exactly the [permissions].
 */
internal fun List<Role>.matching(permissions: Permissions, preferred: Uuid? = null): Role? {
    val granted = permissions.filterValues { it.isNotEmpty() }
    val matches = filter { role -> role.permissions.filterValues { it.isNotEmpty() } == granted }
    return matches.firstOrNull { it.uuid == preferred } ?: matches.firstOrNull()
}

/**
 * Finds the role with the [name], ignoring its case and the spaces around it.
 *
 * @param name The name to look for.
 * @return The role, or `null` when no role has the [name].
 */
internal fun List<Role>.named(name: String): Role? = firstOrNull { it.name.trim().equals(other = name.trim(), ignoreCase = true) }
