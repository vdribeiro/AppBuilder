package com.app.builder.ui.feature.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.fullPermissions
import com.app.builder.test.TestCase

class AccountFormTest: TestCase() {

    /** Verifies that an account form starts without a username, a password, permissions or a preferred role. */
    @Test
    fun defaults() = runUnitTest {
        assertEquals(expected = AccountForm(username = "", password = "", permissions = emptyMap(), preferredRoleUuid = null), actual = AccountForm())
    }

    /** Verifies that the permissions convert into one item per permission type, grouped by kind, named with the translation key of the type, with nothing granted. */
    @Test
    fun permissionItemsAreGroupedByKind() = runUnitTest {
        val items = emptyMap<PermissionType, Map<PermissionAction, PermissionScope>>().toPermissionItems()
        val order = listOf(
            PermissionType.BUILDING, PermissionType.EQUIPMENT, PermissionType.MATERIAL, PermissionType.TASK, PermissionType.TIME_PUNCH, PermissionType.DEVICE_LOCATION,
            PermissionType.USER, PermissionType.ACCOUNT,
            PermissionType.NFC, PermissionType.PUSH, PermissionType.FILE,
            PermissionType.REGISTRY, PermissionType.CONFIG, PermissionType.TRANSLATION, PermissionType.DESIGN, PermissionType.DEVICE_FILE
        )

        assertEquals(expected = PermissionType.entries.toSet(), actual = order.toSet())
        assertEquals(expected = order.map { it.name }, actual = items.map { it.id })
        assertEquals(expected = order.map { "permission_${it.name.lowercase()}" }, actual = items.map { it.name })
        assertTrue(actual = items.flatMap { it.actions }.none { it.mine == true || it.all == true })
    }

    /** Verifies that each item holds one action per action its type can be granted, in action order, named with the translation key of the action. */
    @Test
    fun permissionItemsFollowTypeActions() = runUnitTest {
        val items = fullPermissions.toPermissionItems()

        PermissionType.entries.forEach { permissionType ->
            val actions = items.single { it.id == permissionType.name }.actions
            val expected = permissionType.actions.keys.sorted()
            assertEquals(expected = expected.map { it.name }, actual = actions.map { it.id }, message = permissionType.name)
            assertEquals(expected = expected.map { "permission_action_${it.name.lowercase()}" }, actual = actions.map { it.name }, message = permissionType.name)
        }
    }

    /** Verifies that an action has no own rows checkbox when it cannot be granted on them alone, and no every row checkbox when it cannot be granted on every row. */
    @Test
    fun permissionItemsHideScopesThatCannotBeGranted() = runUnitTest {
        val items = emptyMap<PermissionType, Map<PermissionAction, PermissionScope>>().toPermissionItems()
        val building = items.single { it.id == "BUILDING" }.actions.associateBy { it.id }
        val deviceLocation = items.single { it.id == "DEVICE_LOCATION" }.actions.associateBy { it.id }

        assertEquals(expected = PermissionActionItem(id = "READ", name = "permission_action_read", mine = false, all = false), actual = building["READ"])
        assertEquals(expected = PermissionActionItem(id = "CREATE", name = "permission_action_create", mine = null, all = false), actual = building["CREATE"])
        assertEquals(expected = PermissionActionItem(id = "CREATE", name = "permission_action_create", mine = false, all = null), actual = deviceLocation["CREATE"])
        PermissionType.entries.forEach { permissionType ->
            val actions = items.single { it.id == permissionType.name }.actions.associateBy { it.id }
            permissionType.actions.forEach { [action, scopes] ->
                assertEquals(expected = PermissionScope.MINE in scopes, actual = actions.getValue(key = action.name).mine != null, message = "$permissionType $action")
                assertEquals(expected = PermissionScope.ALL in scopes, actual = actions.getValue(key = action.name).all != null, message = "$permissionType $action")
            }
        }
    }

    /** Verifies that an action granted on every row is checked for every row and for the own rows, one granted on the own rows only for those, and one not granted for neither. */
    @Test
    fun permissionItemsCarryGrantedScopes() = runUnitTest {
        val items = mapOf(
            PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.EDIT to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.ALL)
        ).toPermissionItems()
        val building = items.single { it.id == "BUILDING" }.actions.associateBy { it.id }

        assertEquals(expected = true to true, actual = building.getValue(key = "READ").let { it.mine to it.all })
        assertEquals(expected = true to false, actual = building.getValue(key = "EDIT").let { it.mine to it.all })
        assertEquals(expected = false to false, actual = building.getValue(key = "DELETE").let { it.mine to it.all })
        assertEquals(expected = null to true, actual = building.getValue(key = "CREATE").let { it.mine to it.all })
        assertEquals(expected = null to false, actual = building.getValue(key = "LINK_USER").let { it.mine to it.all })
    }

    /** Verifies that an action checked for every row is granted on every row, whether or not it is also checked for the own rows. */
    @Test
    fun withPermissionAll() = runUnitTest {
        val permissions = mapOf(PermissionType.USER to PermissionType.USER.readOnly)
        val item = PermissionItem(
            id = "BUILDING",
            actions = persistentListOf(
                PermissionActionItem(id = "READ", mine = true, all = true),
                PermissionActionItem(id = "EDIT", mine = false, all = true),
                PermissionActionItem(id = "CREATE", mine = null, all = true),
            )
        )

        assertEquals(
            expected = permissions + (PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.EDIT to PermissionScope.ALL, PermissionAction.CREATE to PermissionScope.ALL)),
            actual = permissions.withPermission(permission = item)
        )
    }

    /** Verifies that an action checked for the own rows only is granted on the own rows, replacing a grant on every row. */
    @Test
    fun withPermissionMineOnly() = runUnitTest {
        val permissions = mapOf(PermissionType.BUILDING to PermissionType.BUILDING.full)
        val item = PermissionItem(
            id = "BUILDING",
            actions = persistentListOf(
                PermissionActionItem(id = "READ", mine = true, all = false),
                PermissionActionItem(id = "CREATE", mine = true, all = null),
            )
        )

        assertEquals(
            expected = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.MINE)),
            actual = permissions.withPermission(permission = item)
        )
    }

    /** Verifies that an action checked for neither scope is removed, the other actions of the item being kept. */
    @Test
    fun withPermissionNeitherRemovesTheAction() = runUnitTest {
        val permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full)
        val item = PermissionItem(
            id = "TASK",
            actions = persistentListOf(
                PermissionActionItem(id = "READ", mine = null, all = true),
                PermissionActionItem(id = "CREATE", mine = null, all = false),
                PermissionActionItem(id = "EDIT", mine = false, all = false),
                PermissionActionItem(id = "DELETE", mine = null, all = null),
            )
        )

        assertEquals(expected = mapOf(PermissionType.TASK to mapOf(PermissionAction.READ to PermissionScope.ALL)), actual = permissions.withPermission(permission = item))
    }

    /** Verifies that an item left with no granted action removes its type from the permissions. */
    @Test
    fun withPermissionNothingGrantedRemovesTheType() = runUnitTest {
        val permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full, PermissionType.USER to PermissionType.USER.readOnly)
        val nothing = persistentListOf(PermissionActionItem(id = "READ", mine = null, all = false), PermissionActionItem(id = "EDIT", mine = false, all = false))

        assertEquals(
            expected = mapOf(PermissionType.USER to PermissionType.USER.readOnly),
            actual = permissions.withPermission(permission = PermissionItem(id = "TASK", actions = nothing))
        )
        assertEquals(expected = permissions, actual = permissions.withPermission(permission = PermissionItem(id = "BUILDING", actions = nothing)))
        assertEquals(expected = permissions - PermissionType.USER, actual = permissions.withPermission(permission = PermissionItem(id = "USER")))
    }

    /** Verifies that an item whose identifier is not a permission type leaves the permissions unchanged, and that an action whose identifier is not an action is skipped. */
    @Test
    fun withPermissionUnknownId() = runUnitTest {
        val permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly)
        val granted = persistentListOf(PermissionActionItem(id = "READ", all = true), PermissionActionItem(id = "UNKNOWN", mine = true, all = true))

        assertEquals(expected = permissions, actual = permissions.withPermission(permission = PermissionItem(id = "UNKNOWN", actions = granted)))
        assertEquals(expected = permissions, actual = permissions.withPermission(permission = PermissionItem(id = "", actions = granted)))
        assertEquals(expected = permissions, actual = permissions.withPermission(permission = PermissionItem(id = "TASK", actions = granted)))
    }

    /** Verifies that converting permissions into items and applying every item back gives the same permissions. */
    @Test
    fun permissionItemsRoundTrip() = runUnitTest {
        val permissions = mapOf(
            PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.ALL, PermissionAction.LINK to PermissionScope.MINE),
            PermissionType.DEVICE_LOCATION to PermissionType.DEVICE_LOCATION.full,
            PermissionType.PUSH to mapOf(PermissionAction.SEND to PermissionScope.ALL),
        )

        val applied = permissions.toPermissionItems().fold(initial = fullPermissions) { result, item -> result.withPermission(permission = item) }

        assertEquals(expected = permissions, actual = applied)
    }

    /** Verifies that an account form prints without its password. */
    @Test
    fun toStringMasksThePassword() = runUnitTest {
        val form = AccountForm(username = "jane", password = "secret_password")

        assertFalse(actual = form.toString().contains(other = "secret_password"))
        assertTrue(actual = form.toString().contains(other = "jane"))
    }
}
