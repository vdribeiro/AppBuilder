package com.app.builder.domain.permission

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.app.builder.test.TestCase

class PermissionTest: TestCase() {

    /** Verifies write grants read, read does not grant write, and an unlisted entity type grants nothing. */
    @Test
    fun grants() = runUnitTest {
        val permissions = mapOf(PermissionType.TASK to Permission.WRITE, PermissionType.USER to Permission.READ)
        assertTrue(actual = permissions.grants(permissionType = PermissionType.TASK, permission = Permission.READ))
        assertTrue(actual = permissions.grants(permissionType = PermissionType.TASK, permission = Permission.WRITE))
        assertTrue(actual = permissions.grants(permissionType = PermissionType.USER, permission = Permission.READ))
        assertFalse(actual = permissions.grants(permissionType = PermissionType.USER, permission = Permission.WRITE))
        assertFalse(actual = permissions.grants(permissionType = PermissionType.BUILDING, permission = Permission.READ))
    }

    /** Verifies the building equipment permission stands on its own, whatever the building and equipment permissions are. */
    @Test
    fun buildingEquipmentIsItsOwnPermission() = runUnitTest {
        val withoutLinks = mapOf(PermissionType.BUILDING to Permission.WRITE, PermissionType.EQUIPMENT to Permission.WRITE)
        assertFalse(actual = withoutLinks.grants(permissionType = PermissionType.BUILDING_EQUIPMENT, permission = Permission.READ))

        val linksOnly = mapOf(PermissionType.BUILDING_EQUIPMENT to Permission.WRITE)
        assertTrue(actual = linksOnly.grants(permissionType = PermissionType.BUILDING_EQUIPMENT, permission = Permission.WRITE))
        assertFalse(actual = linksOnly.grants(permissionType = PermissionType.BUILDING, permission = Permission.READ))
    }

    /** Verifies the building material permission stands on its own, whatever the building and material permissions are. */
    @Test
    fun buildingMaterialIsItsOwnPermission() = runUnitTest {
        val withoutLinks = mapOf(PermissionType.BUILDING to Permission.WRITE, PermissionType.MATERIAL to Permission.WRITE)
        assertFalse(actual = withoutLinks.grants(permissionType = PermissionType.BUILDING_MATERIAL, permission = Permission.READ))

        val linksOnly = mapOf(PermissionType.BUILDING_MATERIAL to Permission.WRITE)
        assertTrue(actual = linksOnly.grants(permissionType = PermissionType.BUILDING_MATERIAL, permission = Permission.WRITE))
        assertFalse(actual = linksOnly.grants(permissionType = PermissionType.BUILDING, permission = Permission.READ))
    }

    /** Verifies the building user permission stands on its own, whatever the building and user permissions are. */
    @Test
    fun buildingUserIsItsOwnPermission() = runUnitTest {
        val withoutLinks = mapOf(PermissionType.BUILDING to Permission.WRITE, PermissionType.USER to Permission.WRITE)
        assertFalse(actual = withoutLinks.grants(permissionType = PermissionType.BUILDING_USER, permission = Permission.READ))

        val linksOnly = mapOf(PermissionType.BUILDING_USER to Permission.WRITE)
        assertTrue(actual = linksOnly.grants(permissionType = PermissionType.BUILDING_USER, permission = Permission.WRITE))
        assertFalse(actual = linksOnly.grants(permissionType = PermissionType.BUILDING, permission = Permission.READ))
    }

    /** Verifies the equipment user permission stands on its own, whatever the equipment and user permissions are. */
    @Test
    fun equipmentUserIsItsOwnPermission() = runUnitTest {
        val withoutLinks = mapOf(PermissionType.EQUIPMENT to Permission.WRITE, PermissionType.USER to Permission.WRITE)
        assertFalse(actual = withoutLinks.grants(permissionType = PermissionType.EQUIPMENT_USER, permission = Permission.READ))

        val linksOnly = mapOf(PermissionType.EQUIPMENT_USER to Permission.WRITE)
        assertTrue(actual = linksOnly.grants(permissionType = PermissionType.EQUIPMENT_USER, permission = Permission.WRITE))
        assertFalse(actual = linksOnly.grants(permissionType = PermissionType.EQUIPMENT, permission = Permission.READ))
    }
}
