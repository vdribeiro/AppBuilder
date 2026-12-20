package com.app.builder.domain.permission

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.app.builder.test.TestCase

class PermissionsTest: TestCase() {

    /** Verifies an action granted on every row is also granted on the own rows, one granted on the own rows is not granted on every row, and an unlisted action or permission type grants nothing. */
    @Test
    fun grants() = runUnitTest {
        val permissions = mapOf(
            PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.EDIT to PermissionScope.MINE),
            PermissionType.USER to mapOf(PermissionAction.READ to PermissionScope.ALL)
        )
        assertTrue(actual = permissions.grants(permissionType = PermissionType.BUILDING, action = PermissionAction.READ))
        assertTrue(actual = permissions.grants(permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE))
        assertTrue(actual = permissions.grants(permissionType = PermissionType.BUILDING, action = PermissionAction.EDIT, scope = PermissionScope.MINE))
        assertFalse(actual = permissions.grants(permissionType = PermissionType.BUILDING, action = PermissionAction.EDIT))
        assertFalse(actual = permissions.grants(permissionType = PermissionType.BUILDING, action = PermissionAction.DELETE, scope = PermissionScope.MINE))
        assertFalse(actual = permissions.grants(permissionType = PermissionType.USER, action = PermissionAction.EDIT, scope = PermissionScope.MINE))
        assertFalse(actual = permissions.grants(permissionType = PermissionType.TASK, action = PermissionAction.READ, scope = PermissionScope.MINE))
    }

    /** Verifies the scope of a granted action is returned, and none for an action that is not granted. */
    @Test
    fun scope() = runUnitTest {
        val permissions = mapOf(PermissionType.TIME_PUNCH to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.CREATE to PermissionScope.MINE))
        assertEquals(expected = PermissionScope.ALL, actual = permissions.scope(permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.READ))
        assertEquals(expected = PermissionScope.MINE, actual = permissions.scope(permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.CREATE))
        assertNull(actual = permissions.scope(permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.DELETE))
        assertNull(actual = permissions.scope(permissionType = PermissionType.TASK, action = PermissionAction.READ))
    }

    /** Verifies a permission type is shown by its read or use action in any scope, by any action when it has neither, and not by another action when it can be read. */
    @Test
    fun shows() = runUnitTest {
        assertTrue(actual = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE)).shows(permissionType = PermissionType.BUILDING))
        assertTrue(actual = mapOf(PermissionType.NFC to mapOf(PermissionAction.USE to PermissionScope.ALL)).shows(permissionType = PermissionType.NFC))
        assertTrue(actual = mapOf(PermissionType.PUSH to mapOf(PermissionAction.BROADCAST to PermissionScope.ALL)).shows(permissionType = PermissionType.PUSH))
        assertFalse(actual = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.CREATE to PermissionScope.ALL)).shows(permissionType = PermissionType.BUILDING))
        assertFalse(actual = emptyMap<PermissionType, Map<PermissionAction, PermissionScope>>().shows(permissionType = PermissionType.BUILDING))
    }

    /** Verifies the actions and scopes a permission type cannot be granted are dropped, with the permission types left with none, and the others kept. */
    @Test
    fun granted() = runUnitTest {
        val permissions = mapOf(
            PermissionType.MATERIAL to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.EDIT to PermissionScope.ALL),
            PermissionType.NFC to mapOf(PermissionAction.READ to PermissionScope.ALL),
            PermissionType.DEVICE_LOCATION to mapOf(PermissionAction.CREATE to PermissionScope.MINE, PermissionAction.EDIT to PermissionScope.ALL)
        )
        assertEquals(
            expected = mapOf(
                PermissionType.MATERIAL to mapOf(PermissionAction.EDIT to PermissionScope.ALL),
                PermissionType.DEVICE_LOCATION to mapOf(PermissionAction.CREATE to PermissionScope.MINE)
            ),
            actual = permissions.granted()
        )
        assertEquals(expected = fullPermissions, actual = fullPermissions.granted())
    }

    /** Verifies the full permissions hold every action of every permission type in its widest scope. */
    @Test
    fun fullPermissionsHoldEveryAction() = runUnitTest {
        PermissionType.entries.forEach { permissionType ->
            assertEquals(expected = permissionType.actions.keys, actual = fullPermissions[permissionType]?.keys)
            permissionType.actions.forEach { [action, scopes] ->
                assertEquals(expected = scopes.max(), actual = fullPermissions.scope(permissionType = permissionType, action = action))
            }
        }
    }

    /** Verifies the read only permissions of a permission type hold its read action, or its use action when it has none, and nothing for one with neither. */
    @Test
    fun readOnly() = runUnitTest {
        assertEquals(expected = mapOf(PermissionAction.READ to PermissionScope.ALL), actual = PermissionType.BUILDING.readOnly)
        assertEquals(expected = mapOf(PermissionAction.USE to PermissionScope.ALL), actual = PermissionType.NFC.readOnly)
        assertEquals(expected = emptyMap(), actual = PermissionType.PUSH.readOnly)
    }

    /** Verifies a write is a create for a row that is not stored or is written again unchanged, a delete for one that becomes deleted, and an edit otherwise, restoring included, while restoring a row of a type that cannot be edited is a delete. */
    @Test
    fun writeAction() = runUnitTest {
        assertEquals(expected = PermissionAction.CREATE, actual = writeAction(permissionType = PermissionType.TASK, stored = false, unchanged = false, storedDeleted = false, deleted = false))
        assertEquals(expected = PermissionAction.CREATE, actual = writeAction(permissionType = PermissionType.TASK, stored = true, unchanged = true, storedDeleted = false, deleted = false))
        assertEquals(expected = PermissionAction.DELETE, actual = writeAction(permissionType = PermissionType.TASK, stored = true, unchanged = false, storedDeleted = false, deleted = true))
        assertEquals(expected = PermissionAction.EDIT, actual = writeAction(permissionType = PermissionType.TASK, stored = true, unchanged = false, storedDeleted = false, deleted = false))
        assertEquals(expected = PermissionAction.EDIT, actual = writeAction(permissionType = PermissionType.TASK, stored = true, unchanged = false, storedDeleted = true, deleted = false))
        assertEquals(expected = PermissionAction.EDIT, actual = writeAction(permissionType = PermissionType.TASK, stored = true, unchanged = false, storedDeleted = true, deleted = true))
        assertEquals(expected = PermissionAction.DELETE, actual = writeAction(permissionType = PermissionType.DEVICE_LOCATION, stored = true, unchanged = false, storedDeleted = true, deleted = false))
        assertEquals(expected = PermissionAction.EDIT, actual = PermissionType.TASK.restoreAction)
        assertEquals(expected = PermissionAction.DELETE, actual = PermissionType.DEVICE_LOCATION.restoreAction)
    }
}
