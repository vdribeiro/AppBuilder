package com.app.builder.ui.feature.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.TestCase

class AccountFormTest: TestCase() {

    /** Verifies that an account form starts without a username, a password or permissions. */
    @Test
    fun defaults() = runUnitTest {
        assertEquals(expected = AccountForm(username = "", password = "", permissions = emptyMap()), actual = AccountForm())
    }

    /** Verifies that the permissions convert into one item per permission type, in order, named with the translation key of the type. */
    @Test
    fun permissionItemsFollowPermissionTypes() = runUnitTest {
        val items = emptyMap<PermissionType, Permission>().toPermissionItems()

        assertEquals(expected = PermissionType.entries.map { it.name }, actual = items.map { it.id })
        assertEquals(expected = PermissionType.entries.map { "permission_${it.name.lowercase()}" }, actual = items.map { it.name })
        assertTrue(actual = items.none { it.read || it.write })
    }

    /** Verifies that an item reads and writes with write permission, only reads with read permission and does neither without a permission. */
    @Test
    fun permissionItemsCarryGrantedAccess() = runUnitTest {
        val items = mapOf(PermissionType.TASK to Permission.WRITE, PermissionType.USER to Permission.READ).toPermissionItems()

        assertEquals(
            expected = PermissionItem(id = "TASK", name = "permission_task", read = true, write = true),
            actual = items.single { it.id == PermissionType.TASK.name }
        )
        assertEquals(
            expected = PermissionItem(id = "USER", name = "permission_user", read = true, write = false),
            actual = items.single { it.id == PermissionType.USER.name }
        )
        val building = items.single { it.id == PermissionType.BUILDING.name }
        assertFalse(actual = building.read)
        assertFalse(actual = building.write)
    }

    /** Verifies that an item with write access grants write permission on its type, whether or not it also has read access. */
    @Test
    fun withPermissionWrite() = runUnitTest {
        val permissions = mapOf(PermissionType.USER to Permission.READ)

        assertEquals(
            expected = mapOf(PermissionType.USER to Permission.READ, PermissionType.TASK to Permission.WRITE),
            actual = permissions.withPermission(permission = PermissionItem(id = "TASK", read = true, write = true))
        )
        assertEquals(
            expected = mapOf(PermissionType.USER to Permission.WRITE),
            actual = permissions.withPermission(permission = PermissionItem(id = "USER", read = false, write = true))
        )
    }

    /** Verifies that an item with only read access grants read permission on its type, replacing a write permission. */
    @Test
    fun withPermissionReadOnly() = runUnitTest {
        val permissions = mapOf(PermissionType.TASK to Permission.WRITE)

        assertEquals(
            expected = mapOf(PermissionType.TASK to Permission.READ),
            actual = permissions.withPermission(permission = PermissionItem(id = "TASK", read = true, write = false))
        )
        assertEquals(
            expected = mapOf(PermissionType.TASK to Permission.WRITE, PermissionType.USER to Permission.READ),
            actual = permissions.withPermission(permission = PermissionItem(id = "USER", read = true, write = false))
        )
    }

    /** Verifies that an item with neither read nor write access removes its type from the permissions. */
    @Test
    fun withPermissionNeitherRemovesTheType() = runUnitTest {
        val permissions = mapOf(PermissionType.TASK to Permission.WRITE, PermissionType.USER to Permission.READ)

        assertEquals(
            expected = mapOf(PermissionType.USER to Permission.READ),
            actual = permissions.withPermission(permission = PermissionItem(id = "TASK", read = false, write = false))
        )
        assertEquals(
            expected = permissions,
            actual = permissions.withPermission(permission = PermissionItem(id = "BUILDING", read = false, write = false))
        )
    }

    /** Verifies that an item whose identifier is not a permission type leaves the permissions unchanged. */
    @Test
    fun withPermissionUnknownId() = runUnitTest {
        val permissions = mapOf(PermissionType.TASK to Permission.READ)

        assertEquals(expected = permissions, actual = permissions.withPermission(permission = PermissionItem(id = "UNKNOWN", read = true, write = true)))
        assertEquals(expected = permissions, actual = permissions.withPermission(permission = PermissionItem(id = "", read = false, write = false)))
    }

    /** Verifies that an account form prints without its password. */
    @Test
    fun toStringMasksThePassword() = runUnitTest {
        val form = AccountForm(username = "jane", password = "secret_password")

        assertFalse(actual = form.toString().contains(other = "secret_password"))
        assertTrue(actual = form.toString().contains(other = "jane"))
    }
}
