package com.app.builder.ui.component.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class NavigationRouteTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(buildings = true, equipments = true, materials = true, tasks = true, timePunches = true, registries = true, home = true, design = true, translations = true) }
    }

    /** Verifies that without an account no route can be opened. */
    @Test
    fun noAccount() = runUnitTest {
        assertTrue(actual = NavigationRoute.entries.none { it.permits(account = null, flags = ClientFlags.value) })
    }

    /** Verifies that an account with every permission opens every domain route, in display order. */
    @Test
    fun everyPermission() = runUnitTest {
        val account = FakeData.adminAccount

        assertEquals(
            expected = listOf(NavigationRoute.HOME, NavigationRoute.TIME_PUNCH, NavigationRoute.MATERIAL, NavigationRoute.EQUIPMENT, NavigationRoute.BUILDING, NavigationRoute.USER, NavigationRoute.TASK, NavigationRoute.REGISTRY),
            actual = NavigationRoute.entries.filter { it.section == NavigationSection.MAIN && it.permits(account = account, flags = ClientFlags.value) }
        )
        assertTrue(actual = NavigationRoute.CONFIG.permits(account = account, flags = ClientFlags.value))
        assertTrue(actual = NavigationRoute.TRANSLATION.permits(account = account, flags = ClientFlags.value))
    }

    /** Verifies that an account without any permission still opens the home, time punch and registry routes. */
    @Test
    fun timePunchNeedsNoPermission() = runUnitTest {
        val account = FakeData.account.copy(permissions = emptyMap())

        assertEquals(
            expected = listOf(NavigationRoute.HOME, NavigationRoute.TIME_PUNCH, NavigationRoute.REGISTRY),
            actual = NavigationRoute.entries.filter { it.section == NavigationSection.MAIN && it.permits(account = account, flags = ClientFlags.value) }
        )
    }

    /** Verifies that an account without any permission opens the registry route while the registries flag is on, and not while it is off. */
    @Test
    fun registryNeedsNoPermission() = runUnitTest {
        val account = FakeData.account.copy(permissions = emptyMap())
        assertTrue(actual = NavigationRoute.REGISTRY.permits(account = account, flags = ClientFlags.value))

        ClientFlags.set { it.copy(registries = false) }
        assertFalse(actual = NavigationRoute.REGISTRY.permits(account = account, flags = ClientFlags.value))
    }

    /** Verifies that an account without any permission opens the device location route while the device locations flag is on, and not while it is off. */
    @Test
    fun deviceLocationNeedsNoPermission() = runUnitTest {
        val account = FakeData.account.copy(permissions = emptyMap())

        ClientFlags.set { it.copy(deviceLocations = true) }
        assertTrue(actual = NavigationRoute.DEVICE_LOCATION.permits(account = account, flags = ClientFlags.value))

        ClientFlags.set { it.copy(deviceLocations = false) }
        assertFalse(actual = NavigationRoute.DEVICE_LOCATION.permits(account = account, flags = ClientFlags.value))
    }

    /** Verifies that a route whose client feature flag is off cannot be opened, even with the permission. */
    @Test
    fun featureFlagOff() = runUnitTest {
        ClientFlags.set { it.copy(tasks = false, timePunches = false, equipments = false, materials = false, buildings = false, design = false) }
        val account = FakeData.adminAccount

        assertFalse(actual = NavigationRoute.TASK.permits(account = account, flags = ClientFlags.value))
        assertFalse(actual = NavigationRoute.TIME_PUNCH.permits(account = account, flags = ClientFlags.value))
        assertFalse(actual = NavigationRoute.EQUIPMENT.permits(account = account, flags = ClientFlags.value))
        assertFalse(actual = NavigationRoute.MATERIAL.permits(account = account, flags = ClientFlags.value))
        assertFalse(actual = NavigationRoute.BUILDING.permits(account = account, flags = ClientFlags.value))
        assertTrue(actual = NavigationRoute.entries.filter { it.section == NavigationSection.DESIGN }.none { it.permits(account = account, flags = ClientFlags.value) })
    }

    /** Verifies that every design route is opened only when the design flag is on and the account is granted read on the design permission, which write also grants. */
    @Test
    fun designRoutesNeedTheDesignPermission() = runUnitTest {
        val routes = NavigationRoute.entries.filter { it.section == NavigationSection.DESIGN }
        val without = FakeData.account.copy(permissions = emptyMap())
        val read = FakeData.account.copy(permissions = mapOf(PermissionType.DESIGN to Permission.READ))
        val write = FakeData.account.copy(permissions = mapOf(PermissionType.DESIGN to Permission.WRITE))

        assertEquals(expected = 5, actual = routes.size)
        assertTrue(actual = routes.none { it.permits(account = without, flags = ClientFlags.value) })
        assertTrue(actual = routes.all { it.permits(account = read, flags = ClientFlags.value) })
        assertTrue(actual = routes.all { it.permits(account = write, flags = ClientFlags.value) })

        ClientFlags.set { it.copy(design = false) }
        assertTrue(actual = routes.none { it.permits(account = write, flags = ClientFlags.value) })
    }

    /** Verifies that the camera, audio and device files routes need only their client feature flags. */
    @Test
    fun hardwareRoutesNeedNoPermission() = runUnitTest {
        val account = FakeData.account.copy(permissions = emptyMap())
        val routes = listOf(NavigationRoute.CAMERA, NavigationRoute.AUDIO, NavigationRoute.DEVICE_FILE)

        ClientFlags.set { it.copy(camera = true, audio = true, deviceFiles = true) }
        routes.forEach { assertTrue(actual = it.permits(account = account, flags = ClientFlags.value), message = it.name) }

        ClientFlags.set { it.copy(camera = false, audio = false, deviceFiles = false) }
        routes.forEach { assertFalse(actual = it.permits(account = account, flags = ClientFlags.value), message = it.name) }
    }

    /** Verifies that the configs, translations, notifications and NFC routes are opened only when the account is granted read on their permission type, which write also grants. */
    @Test
    fun systemRoutesNeedTheirPermission() = runUnitTest {
        ClientFlags.set { it.copy(notifications = true, nfc = true) }
        val routes = mapOf(
            NavigationRoute.CONFIG to PermissionType.CONFIG,
            NavigationRoute.TRANSLATION to PermissionType.TRANSLATION,
            NavigationRoute.NOTIFICATION to PermissionType.NOTIFICATION,
            NavigationRoute.NFC to PermissionType.NFC,
        )

        routes.forEach { (route, permissionType) ->
            val without = FakeData.account.copy(permissions = emptyMap())
            val read = FakeData.account.copy(permissions = mapOf(permissionType to Permission.READ))
            val write = FakeData.account.copy(permissions = mapOf(permissionType to Permission.WRITE))

            assertFalse(actual = route.permits(account = without, flags = ClientFlags.value), message = route.name)
            assertTrue(actual = route.permits(account = read, flags = ClientFlags.value), message = route.name)
            assertTrue(actual = route.permits(account = write, flags = ClientFlags.value), message = route.name)
        }
    }
}
