package com.app.builder.ui.component.link

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.Permissions
import com.app.builder.test.TestCase

class LinkPermissionsTest: TestCase() {

    /** Permissions reading materials and buildings on every row, without any link action. */
    private val read: Permissions = mapOf(PermissionType.MATERIAL to PermissionType.MATERIAL.readOnly, PermissionType.BUILDING to PermissionType.BUILDING.readOnly)

    /**
     * Works out the permissions of an account with the given [permissions] on the links from a building to materials.
     *
     * @param permissions The permissions of the account.
     * @param enabled Whether the links are enabled.
     * @param mine Whether the building is one of the account's own.
     * @return The link permissions.
     */
    private fun linkPermissions(permissions: Permissions, enabled: Boolean = true, mine: Boolean = false): LinkPermissions =
        Account(username = "user", permissions = permissions).linkPermissions(
            enabled = enabled,
            linked = PermissionType.MATERIAL,
            owner = PermissionType.BUILDING,
            action = PermissionAction.LINK,
            mine = mine
        )

    /**
     * Adds the grant of an action on buildings to these permissions.
     *
     * @receiver The permissions to add to.
     * @param action The action to grant.
     * @param scope The scope to grant it in.
     * @return The permissions with the grant.
     */
    private fun Permissions.withBuilding(action: PermissionAction, scope: PermissionScope): Permissions =
        this + (PermissionType.BUILDING to this[PermissionType.BUILDING].orEmpty() + (action to scope))

    /** Verifies that links can be read with read permission on the linked and the owner entities, and edited with the link action on the owner entities. */
    @Test
    fun readAndEdit() = runUnitTest {
        assertEquals(expected = LinkPermissions(canRead = true), actual = linkPermissions(permissions = read))
        assertEquals(
            expected = LinkPermissions(canRead = true, canEdit = true),
            actual = linkPermissions(permissions = read.withBuilding(action = PermissionAction.LINK, scope = PermissionScope.ALL))
        )
    }

    /** Verifies that links can be read when the owner entities are read on the account's own rows only. */
    @Test
    fun readWithOwnerReadOnOwnRows() = runUnitTest {
        assertEquals(
            expected = LinkPermissions(canRead = true),
            actual = linkPermissions(permissions = read.withBuilding(action = PermissionAction.READ, scope = PermissionScope.MINE))
        )
    }

    /** Verifies that the link action granted on the account's own rows edits the links of an own row and not the links of any other row. */
    @Test
    fun editOnOwnRowsOnly() = runUnitTest {
        val permissions = read.withBuilding(action = PermissionAction.LINK, scope = PermissionScope.MINE)

        assertEquals(expected = LinkPermissions(canRead = true, canEdit = true), actual = linkPermissions(permissions = permissions, mine = true))
        assertEquals(expected = LinkPermissions(canRead = true), actual = linkPermissions(permissions = permissions))
    }

    /** Verifies that the link action granted on every row edits the links of an own row. */
    @Test
    fun editOwnRowWithEveryRowGranted() = runUnitTest {
        val permissions = read.withBuilding(action = PermissionAction.LINK, scope = PermissionScope.ALL)

        assertEquals(expected = LinkPermissions(canRead = true, canEdit = true), actual = linkPermissions(permissions = permissions, mine = true))
    }

    /** Verifies that links are not edited by an action other than the one given. */
    @Test
    fun otherActionDoesNotEdit() = runUnitTest {
        val permissions = read
            .withBuilding(action = PermissionAction.LINK_USER, scope = PermissionScope.ALL)
            .withBuilding(action = PermissionAction.EDIT, scope = PermissionScope.ALL)

        assertEquals(expected = LinkPermissions(canRead = true), actual = linkPermissions(permissions = permissions))
    }

    /** Verifies that there are no link permissions without an account, with the links disabled, or without read permission on the linked or the owner entities. */
    @Test
    fun none() = runUnitTest {
        val all = mapOf(PermissionType.MATERIAL to PermissionType.MATERIAL.full, PermissionType.BUILDING to PermissionType.BUILDING.full)

        assertEquals(
            expected = LinkPermissions(),
            actual = null.linkPermissions(enabled = true, linked = PermissionType.MATERIAL, owner = PermissionType.BUILDING, action = PermissionAction.LINK)
        )
        assertEquals(expected = LinkPermissions(), actual = linkPermissions(permissions = all, enabled = false))
        assertEquals(expected = LinkPermissions(), actual = linkPermissions(permissions = all - PermissionType.MATERIAL))
        assertEquals(expected = LinkPermissions(), actual = linkPermissions(permissions = all - PermissionType.BUILDING))
        assertEquals(
            expected = LinkPermissions(),
            actual = linkPermissions(permissions = all + (PermissionType.BUILDING to PermissionType.BUILDING.full - PermissionAction.READ))
        )
    }
}
