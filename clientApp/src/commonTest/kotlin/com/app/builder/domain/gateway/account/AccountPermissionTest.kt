package com.app.builder.domain.gateway.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.core.telemetry.TelemetryEngine
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.Permissions
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class AccountPermissionTest: TestCase() {

    /** An account allowed to read equipments but not to change them. */
    private val readOnlyAccount: Account = FakeData.account.copy(permissions = mapOf(PermissionType.EQUIPMENT to PermissionType.EQUIPMENT.readOnly))

    /** An account allowed to read, edit and delete its own buildings, and to create buildings. */
    private val mineAccount: Account = FakeData.account.copy(
        permissions = mapOf(
            PermissionType.BUILDING to mapOf(
                PermissionAction.READ to PermissionScope.MINE,
                PermissionAction.CREATE to PermissionScope.ALL,
                PermissionAction.EDIT to PermissionScope.MINE,
                PermissionAction.DELETE to PermissionScope.MINE,
            )
        )
    )

    /** Verifies a granted permission returns no failure and reports nothing through telemetry. */
    @Test
    fun returnsNullWhenPermissionIsGranted() = runUnitTest {
        val errors = collectErrors()

        assertNull(actual = readOnlyAccount.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ))
        assertTrue(actual = errors.isEmpty())
    }

    /** Verifies a denied permission returns the failure and reports it through telemetry under the given tag. */
    @Test
    fun returnsFailureAndReportsWhenPermissionIsDenied() = runUnitTest {
        val errors = collectErrors()

        val throwable = assertNotNull(actual = readOnlyAccount.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.EDIT))

        assertEquals(expected = "User does not have EDIT ALL permission for EQUIPMENT", actual = throwable.message)
        val [message, reported] = errors.single()
        assertEquals(expected = "Invalid permissions", actual = message)
        assertSame(expected = throwable, actual = reported)
    }

    /** Verifies an action granted on the account's own rows is granted in that scope and denied on every row. */
    @Test
    fun mineScopeIsDeniedOnEveryRow() = runUnitTest {
        val errors = collectErrors()

        assertNull(actual = mineAccount.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.EDIT, scope = PermissionScope.MINE))
        val throwable = assertNotNull(actual = mineAccount.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.EDIT))

        assertEquals(expected = "User does not have EDIT ALL permission for BUILDING", actual = throwable.message)
        assertEquals(expected = 1, actual = errors.size)
    }

    /** Verifies an action granted on every row is also granted on the account's own rows. */
    @Test
    fun allScopeIsGrantedOnOwnRows() = runUnitTest {
        assertNull(actual = readOnlyAccount.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE))
        assertNull(actual = mineAccount.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.CREATE, scope = PermissionScope.MINE))
    }

    /** Verifies a write of a row that is not stored needs the create action. */
    @Test
    fun validateWriteNeedsCreateForNewRow() = runUnitTest {
        assertNull(actual = mineAccount.validateWrite(tag = TAG, permissionType = PermissionType.BUILDING, stored = false, deleted = false))
        assertNotNull(actual = readOnlyAccount.validateWrite(tag = TAG, permissionType = PermissionType.EQUIPMENT, stored = false, deleted = false))
    }

    /** Verifies a write of a stored row needs the edit action in the scope of the row. */
    @Test
    fun validateWriteNeedsEditForStoredRow() = runUnitTest {
        assertNull(actual = mineAccount.validateWrite(tag = TAG, permissionType = PermissionType.BUILDING, stored = true, deleted = false, mine = true))
        val throwable = assertNotNull(actual = mineAccount.validateWrite(tag = TAG, permissionType = PermissionType.BUILDING, stored = true, deleted = false))

        assertEquals(expected = "User does not have EDIT ALL permission for BUILDING", actual = throwable.message)
    }

    /** Verifies a write that deletes a stored row needs the delete action, and one that restores a deleted row needs the edit action. */
    @Test
    fun validateWriteNeedsDeleteToDeleteAndEditToRestore() = runUnitTest {
        val deleteOnly = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.DELETE to PermissionScope.ALL)))
        val editOnly = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.EDIT to PermissionScope.ALL)))

        assertNull(actual = deleteOnly.validateWrite(tag = TAG, permissionType = PermissionType.BUILDING, stored = true, deleted = true))
        assertNotNull(actual = editOnly.validateWrite(tag = TAG, permissionType = PermissionType.BUILDING, stored = true, deleted = true))
        assertNull(actual = editOnly.validateWrite(tag = TAG, permissionType = PermissionType.BUILDING, stored = true, deleted = false, storedDeleted = true))
        assertNotNull(actual = deleteOnly.validateWrite(tag = TAG, permissionType = PermissionType.BUILDING, stored = true, deleted = false, storedDeleted = true))
        assertNull(actual = editOnly.validateWrite(tag = TAG, permissionType = PermissionType.BUILDING, stored = true, deleted = true, storedDeleted = true))
    }

    /** Verifies any of the create, edit and delete actions is enough in any scope, and a read action is not. */
    @Test
    fun validateAnyPermissionAcceptsAnyWriteActionInAnyScope() = runUnitTest {
        val errors = collectErrors()
        val deleteMine = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.DELETE to PermissionScope.MINE)))

        assertNull(actual = deleteMine.validateAnyPermission(tag = TAG, permissionType = PermissionType.BUILDING))
        assertNull(actual = mineAccount.validateAnyPermission(tag = TAG, permissionType = PermissionType.BUILDING))
        assertTrue(actual = errors.isEmpty())

        val throwable = assertNotNull(actual = readOnlyAccount.validateAnyPermission(tag = TAG, permissionType = PermissionType.EQUIPMENT))

        assertEquals(expected = "User does not have any of the [CREATE, EDIT, DELETE] permissions for EQUIPMENT", actual = throwable.message)
        assertSame(expected = throwable, actual = errors.single().second)
    }

    /** Verifies only the given actions are accepted when a set of actions is passed. */
    @Test
    fun validateAnyPermissionChecksGivenActions() = runUnitTest {
        assertNull(actual = readOnlyAccount.validateAnyPermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, actions = setOf(PermissionAction.READ, PermissionAction.LINK_USER)))
        assertNotNull(actual = mineAccount.validateAnyPermission(tag = TAG, permissionType = PermissionType.BUILDING, actions = setOf(PermissionAction.LINK, PermissionAction.LINK_USER)))
    }

    /** Verifies that the flow is built again when the permissions of the account change, and not when anything else of the account changes. */
    @Test
    fun flatMapPermissionsBuildsAgainWhenPermissionsChange() = runUnitTest { dispatcher ->
        val account = MutableStateFlow(value = readOnlyAccount)
        val built = mutableListOf<Permissions>()
        backgroundScope.launch(context = dispatcher) {
            account.flatMapPermissions {
                built.add(element = account.value.permissions)
                emptyFlow<Unit>()
            }.collect {}
        }

        account.value = readOnlyAccount.copy(username = "renamed")
        account.value = readOnlyAccount.copy(permissions = emptyMap())

        assertEquals(expected = listOf(readOnlyAccount.permissions, emptyMap()), actual = built)
    }

    /** Verifies an entity type missing from the account permissions is denied. */
    @Test
    fun returnsFailureWhenEntityTypeIsNotListed() = runUnitTest {
        val errors = collectErrors()

        assertNotNull(actual = readOnlyAccount.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ))
        assertEquals(expected = 1, actual = errors.size)
    }

    /** Verifies only the rows whose unique identifier is one of the account's own are kept. */
    @Test
    fun filterMineKeepsOwnRows() = runUnitTest {
        val own = Uuid.random()
        val other = Uuid.random()

        val rows = flowOf(value = listOf(own, other)).filterMine(mine = flowOf(value = listOf(own))) { it }.first()

        assertEquals(expected = listOf(own), actual = rows)
    }

    /** Verifies every row is kept when no unique identifiers of own rows are given. */
    @Test
    fun filterMineKeepsEveryRowWithoutOwnRows() = runUnitTest {
        val rows = listOf(Uuid.random(), Uuid.random())

        assertEquals(expected = rows, actual = flowOf(value = rows).filterMine(mine = null) { it }.first())
    }

    /**
     * Registers a telemetry engine that collects the errors reported under [TAG].
     *
     * @return The collected error messages paired with their throwables.
     */
    private fun collectErrors(): List<Pair<String, Throwable?>> {
        val errors = mutableListOf<Pair<String, Throwable?>>()
        Telemetry.engines += object: TelemetryEngine {
            override fun info(tag: String, message: String) {}
            override fun error(tag: String, message: String, throwable: Throwable?) {
                if (tag == TAG) errors.add(element = message to throwable)
            }

            override fun feedback(message: String) {}
        }
        return errors
    }

    private companion object {
        private const val TAG = "AccountPermissionTest"
    }
}
