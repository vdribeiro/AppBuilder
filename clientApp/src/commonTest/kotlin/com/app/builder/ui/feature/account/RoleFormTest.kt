package com.app.builder.ui.feature.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.role.Role
import com.app.builder.test.TestCase

class RoleFormTest: TestCase() {

    /** A role reading every task. */
    private val reader = Role(name = "Reader", description = "Reads tasks", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly))

    /** A role granted every action on tasks. */
    private val manager = Role(name = "manager", description = "Manages tasks", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full))

    /** Verifies that a role form starts without a name or a description. */
    @Test
    fun defaults() = runUnitTest {
        assertEquals(expected = RoleForm(name = "", description = ""), actual = RoleForm())
    }

    /** Verifies that a role converts into an item identified by its UUID, with its name and description. */
    @Test
    fun toRoleItem() = runUnitTest {
        assertEquals(expected = RoleItem(id = reader.uuid.toString(), name = "Reader", description = "Reads tasks"), actual = reader.toRoleItem())
    }

    /** Verifies that roles convert into items in the order of the roles. */
    @Test
    fun toRoleItems() = runUnitTest {
        assertEquals(expected = persistentListOf(reader.toRoleItem(), manager.toRoleItem()), actual = listOf(reader, manager).toRoleItems())
        assertEquals(expected = persistentListOf(), actual = emptyList<Role>().toRoleItems())
    }

    /** Verifies that the active roles leave out the deleted ones and are sorted by name, ignoring case. */
    @Test
    fun active() = runUnitTest {
        val deleted = Role(name = "Auditor", deletedAt = now())
        val zebra = Role(name = "Zebra")

        assertEquals(expected = listOf(manager, reader, zebra), actual = listOf(zebra, reader, deleted, manager).active())
    }

    /** Verifies that the role holding exactly the permissions is found, and none when no role holds them. */
    @Test
    fun matching() = runUnitTest {
        val roles = listOf(reader, manager)

        assertEquals(expected = manager, actual = roles.matching(permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full)))
        assertEquals(expected = reader, actual = roles.matching(permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly)))
        assertNull(actual = roles.matching(permissions = emptyMap()))
        assertNull(actual = roles.matching(permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly, PermissionType.USER to PermissionType.USER.readOnly)))
        assertNull(actual = roles.matching(permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full - PermissionAction.DELETE)))
    }

    /** Verifies that an action granted in another scope does not match. */
    @Test
    fun matchingComparesScopes() = runUnitTest {
        val own = Role(name = "Own", permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE)))

        assertEquals(expected = own, actual = listOf(own).matching(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE))))
        assertNull(actual = listOf(own).matching(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.ALL))))
    }

    /** Verifies that a permission type without any action counts as not granted, on the role and on the permissions matched. */
    @Test
    fun matchingIgnoresTypesWithoutActions() = runUnitTest {
        val empty = Role(name = "Empty", permissions = mapOf(PermissionType.USER to emptyMap()))

        assertEquals(expected = empty, actual = listOf(empty).matching(permissions = emptyMap()))
        assertEquals(
            expected = reader,
            actual = listOf(reader).matching(permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly, PermissionType.USER to emptyMap()))
        )
    }

    /** Verifies that among several roles holding the permissions the preferred one is found, and the first of them when the preferred role is not one of them or none is given. */
    @Test
    fun matchingPreferred() = runUnitTest {
        val twin = reader.copy(uuid = uuid(), name = "Twin")
        val roles = listOf(reader, twin, manager)

        assertEquals(expected = twin, actual = roles.matching(permissions = reader.permissions, preferred = twin.uuid))
        assertEquals(expected = reader, actual = roles.matching(permissions = reader.permissions, preferred = reader.uuid))
        assertEquals(expected = reader, actual = roles.matching(permissions = reader.permissions, preferred = manager.uuid))
        assertEquals(expected = reader, actual = roles.matching(permissions = reader.permissions, preferred = uuid()))
        assertEquals(expected = reader, actual = roles.matching(permissions = reader.permissions))
    }

    /** Verifies that a role is found by its name, ignoring the case and the spaces around it, and none when no role has the name. */
    @Test
    fun named() = runUnitTest {
        val roles = listOf(reader, manager)

        assertEquals(expected = reader, actual = roles.named(name = "Reader"))
        assertEquals(expected = reader, actual = roles.named(name = "  reader "))
        assertEquals(expected = manager, actual = roles.named(name = "MANAGER"))
        assertNull(actual = roles.named(name = "Read"))
        assertNull(actual = roles.named(name = ""))
    }
}
