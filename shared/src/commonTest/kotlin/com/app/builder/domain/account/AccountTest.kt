package com.app.builder.domain.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class AccountTest: TestCase() {

    /** Verifies an action granted on every row is held on every row and on the own rows. */
    @Test
    fun actionOnEveryRowCoversOwnRows() = runUnitTest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.EDIT to PermissionScope.ALL)))
        assertTrue(actual = account.hasPermission(permissionType = PermissionType.BUILDING, action = PermissionAction.EDIT))
        assertTrue(actual = account.hasPermission(permissionType = PermissionType.BUILDING, action = PermissionAction.EDIT, scope = PermissionScope.MINE))
    }

    /** Verifies an action granted on the own rows is held on them but not on every row. */
    @Test
    fun actionOnOwnRowsDoesNotCoverEveryRow() = runUnitTest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.EDIT to PermissionScope.MINE)))
        assertTrue(actual = account.hasPermission(permissionType = PermissionType.BUILDING, action = PermissionAction.EDIT, scope = PermissionScope.MINE))
        assertFalse(actual = account.hasPermission(permissionType = PermissionType.BUILDING, action = PermissionAction.EDIT))
    }

    /** Verifies an action or a permission type missing from the permissions map is not held in any scope. */
    @Test
    fun missingPermissionGrantsNothing() = runUnitTest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.TASK to mapOf(PermissionAction.READ to PermissionScope.ALL)))
        assertFalse(actual = account.hasPermission(permissionType = PermissionType.TASK, action = PermissionAction.EDIT, scope = PermissionScope.MINE))
        assertFalse(actual = account.hasPermission(permissionType = PermissionType.USER, action = PermissionAction.READ, scope = PermissionScope.MINE))
    }

    /** Verifies the admin fake account holds every action of every permission type while the regular fake account only reads its granted permission types. */
    @Test
    fun fakeAccountsPermissions() = runUnitTest {
        PermissionType.entries.forEach { type ->
            type.actions.keys.forEach { action ->
                assertTrue(actual = FakeData.adminAccount.hasPermission(permissionType = type, action = action, scope = PermissionScope.MINE))
            }
        }
        assertTrue(actual = FakeData.account.hasPermission(permissionType = PermissionType.USER, action = PermissionAction.READ))
        assertFalse(actual = FakeData.account.hasPermission(permissionType = PermissionType.USER, action = PermissionAction.EDIT, scope = PermissionScope.MINE))
        assertTrue(actual = FakeData.account.hasPermission(permissionType = PermissionType.TASK, action = PermissionAction.READ))
        assertFalse(actual = FakeData.account.hasPermission(permissionType = PermissionType.TASK, action = PermissionAction.CREATE))
        assertTrue(actual = FakeData.account.hasPermission(permissionType = PermissionType.CONFIG, action = PermissionAction.READ))
        assertFalse(actual = FakeData.account.hasPermission(permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT))
        assertTrue(actual = FakeData.account.hasPermission(permissionType = PermissionType.NFC, action = PermissionAction.USE))
        assertFalse(actual = FakeData.account.hasPermission(permissionType = PermissionType.PUSH, action = PermissionAction.SEND))
        assertFalse(actual = FakeData.account.hasPermission(permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.READ, scope = PermissionScope.MINE))
    }

    /** Verifies an account survives a JSON round trip, including its permissions map. */
    @Test
    fun serializationRoundTrip() = runUnitTest {
        assertEquals(
            expected = FakeData.account,
            actual = decode(value = assertNotNull(actual = encode(value = FakeData.account)))
        )
    }
}
