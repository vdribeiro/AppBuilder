package com.app.builder.ui.component.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class NavigationRouteTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(buildings = true, equipments = true, materials = true, tasks = true, files = true, timePunches = true, registries = true, home = true, design = true, translations = true) }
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
            expected = listOf(
                NavigationRoute.HOME,
                NavigationRoute.TIME_PUNCH,
                NavigationRoute.MATERIAL,
                NavigationRoute.EQUIPMENT,
                NavigationRoute.BUILDING,
                NavigationRoute.TASK,
                NavigationRoute.FILE,
                NavigationRoute.USER,
                NavigationRoute.REGISTRY
            ),
            actual = NavigationRoute.entries.filter { it.section == NavigationSection.MAIN && it.permits(account = account, flags = ClientFlags.value) }
        )
        assertTrue(actual = NavigationRoute.CONFIG.permits(account = account, flags = ClientFlags.value))
        assertTrue(actual = NavigationRoute.TRANSLATION.permits(account = account, flags = ClientFlags.value))
    }

    /** Verifies that an account without any permission opens only the home route among the domain ones. */
    @Test
    fun noPermission() = runUnitTest {
        ClientFlags.set { it.copy(deviceLocations = true) }
        val account = FakeData.account.copy(permissions = emptyMap())

        assertEquals(
            expected = listOf(NavigationRoute.HOME),
            actual = NavigationRoute.entries.filter { it.section == NavigationSection.MAIN && it.permits(account = account, flags = ClientFlags.value) }
        )
    }

    /** Verifies that the time punch, device location and registry routes are opened with read granted on the account's own rows or on every row, and not without it or while their flag is off. */
    @Test
    fun ownRowsRoutesNeedReadInAnyScope() = runUnitTest {
        ClientFlags.set { it.copy(deviceLocations = true) }
        val routes = mapOf(
            NavigationRoute.TIME_PUNCH to PermissionType.TIME_PUNCH,
            NavigationRoute.DEVICE_LOCATION to PermissionType.DEVICE_LOCATION,
            NavigationRoute.REGISTRY to PermissionType.REGISTRY,
        )

        routes.forEach { [route, permissionType] ->
            val without = FakeData.account.copy(permissions = emptyMap())
            val mine = FakeData.account.copy(permissions = mapOf(permissionType to mapOf(PermissionAction.READ to PermissionScope.MINE)))
            val all = FakeData.account.copy(permissions = mapOf(permissionType to mapOf(PermissionAction.READ to PermissionScope.ALL)))

            assertFalse(actual = route.permits(account = without, flags = ClientFlags.value), message = route.name)
            assertTrue(actual = route.permits(account = mine, flags = ClientFlags.value), message = route.name)
            assertTrue(actual = route.permits(account = all, flags = ClientFlags.value), message = route.name)
        }

        ClientFlags.set { it.copy(timePunches = false, deviceLocations = false, registries = false) }
        routes.keys.forEach { assertFalse(actual = it.permits(account = FakeData.adminAccount, flags = ClientFlags.value), message = it.name) }
    }

    /** Verifies that a route of a type with a read action is not opened by an account granted only other actions on it. */
    @Test
    fun actionsWithoutReadDoNotOpenARoute() = runUnitTest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to PermissionType.BUILDING.full - PermissionAction.READ))

        assertFalse(actual = NavigationRoute.BUILDING.permits(account = account, flags = ClientFlags.value))
    }

    /** Verifies that the building and equipment routes are opened with read granted on the account's own rows only. */
    @Test
    fun linkedRowsRoutesOpenWithReadOnOwnRows() = runUnitTest {
        listOf(NavigationRoute.BUILDING to PermissionType.BUILDING, NavigationRoute.EQUIPMENT to PermissionType.EQUIPMENT).forEach { [route, permissionType] ->
            val account = FakeData.account.copy(permissions = mapOf(permissionType to mapOf(PermissionAction.READ to PermissionScope.MINE)))

            assertTrue(actual = route.permits(account = account, flags = ClientFlags.value), message = route.name)
        }
    }

    /** Verifies that a route whose client feature flag is off cannot be opened, even with the permission. */
    @Test
    fun featureFlagOff() = runUnitTest {
        ClientFlags.set { it.copy(tasks = false, files = false, timePunches = false, equipments = false, materials = false, buildings = false, design = false) }
        val account = FakeData.adminAccount

        assertFalse(actual = NavigationRoute.TASK.permits(account = account, flags = ClientFlags.value))
        assertFalse(actual = NavigationRoute.FILE.permits(account = account, flags = ClientFlags.value))
        assertFalse(actual = NavigationRoute.TIME_PUNCH.permits(account = account, flags = ClientFlags.value))
        assertFalse(actual = NavigationRoute.EQUIPMENT.permits(account = account, flags = ClientFlags.value))
        assertFalse(actual = NavigationRoute.MATERIAL.permits(account = account, flags = ClientFlags.value))
        assertFalse(actual = NavigationRoute.BUILDING.permits(account = account, flags = ClientFlags.value))
        assertTrue(actual = NavigationRoute.entries.filter { it.section == NavigationSection.DESIGN }.none { it.permits(account = account, flags = ClientFlags.value) })
    }

    /** Verifies that every design route is opened only when the design flag is on and the account is granted the use action on the design permission. */
    @Test
    fun designRoutesNeedTheDesignPermission() = runUnitTest {
        val routes = NavigationRoute.entries.filter { it.section == NavigationSection.DESIGN }
        val without = FakeData.account.copy(permissions = emptyMap())
        val use = FakeData.account.copy(permissions = mapOf(PermissionType.DESIGN to mapOf(PermissionAction.USE to PermissionScope.ALL)))

        assertEquals(expected = 5, actual = routes.size)
        assertTrue(actual = routes.none { it.permits(account = without, flags = ClientFlags.value) })
        assertTrue(actual = routes.all { it.permits(account = use, flags = ClientFlags.value) })

        ClientFlags.set { it.copy(design = false) }
        assertTrue(actual = routes.none { it.permits(account = use, flags = ClientFlags.value) })
    }

    /** Verifies that the device files route is opened only when the device files flag is on and the account is granted the use action on the device files permission. */
    @Test
    fun deviceFilesRouteNeedsTheDeviceFilesPermission() = runUnitTest {
        val without = FakeData.account.copy(permissions = emptyMap())
        val use = FakeData.account.copy(permissions = mapOf(PermissionType.DEVICE_FILE to mapOf(PermissionAction.USE to PermissionScope.ALL)))

        ClientFlags.set { it.copy(deviceFiles = true) }
        assertFalse(actual = NavigationRoute.DEVICE_FILE.permits(account = without, flags = ClientFlags.value))
        assertTrue(actual = NavigationRoute.DEVICE_FILE.permits(account = use, flags = ClientFlags.value))

        ClientFlags.set { it.copy(deviceFiles = false) }
        assertFalse(actual = NavigationRoute.DEVICE_FILE.permits(account = use, flags = ClientFlags.value))
    }

    /** Verifies that the camera and audio routes need only their client feature flags. */
    @Test
    fun hardwareRoutesNeedNoPermission() = runUnitTest {
        val account = FakeData.account.copy(permissions = emptyMap())
        val routes = listOf(NavigationRoute.CAMERA, NavigationRoute.AUDIO)

        ClientFlags.set { it.copy(camera = true, audio = true) }
        routes.forEach { assertTrue(actual = it.permits(account = account, flags = ClientFlags.value), message = it.name) }

        ClientFlags.set { it.copy(camera = false, audio = false) }
        routes.forEach { assertFalse(actual = it.permits(account = account, flags = ClientFlags.value), message = it.name) }
    }

    /** Verifies that the configs, translations and NFC routes are opened only when the account is granted read or use on their permission type, which every action together also grants. */
    @Test
    fun systemRoutesNeedTheirPermission() = runUnitTest {
        ClientFlags.set { it.copy(nfc = true) }
        val routes = mapOf(
            NavigationRoute.CONFIG to PermissionType.CONFIG,
            NavigationRoute.TRANSLATION to PermissionType.TRANSLATION,
            NavigationRoute.NFC to PermissionType.NFC,
        )

        routes.forEach { [route, permissionType] ->
            val without = FakeData.account.copy(permissions = emptyMap())
            val read = FakeData.account.copy(permissions = mapOf(permissionType to permissionType.readOnly))
            val full = FakeData.account.copy(permissions = mapOf(permissionType to permissionType.full))

            assertFalse(actual = route.permits(account = without, flags = ClientFlags.value), message = route.name)
            assertTrue(actual = route.permits(account = read, flags = ClientFlags.value), message = route.name)
            assertTrue(actual = route.permits(account = full, flags = ClientFlags.value), message = route.name)
        }
    }

    /** Verifies that the push route is opened when the account is granted either of the send and broadcast actions, and not without both. */
    @Test
    fun pushRouteNeedsAnyPushAction() = runUnitTest {
        ClientFlags.set { it.copy(notifications = true) }
        val without = FakeData.account.copy(permissions = emptyMap())
        val send = FakeData.account.copy(permissions = mapOf(PermissionType.PUSH to mapOf(PermissionAction.SEND to PermissionScope.ALL)))
        val broadcast = FakeData.account.copy(permissions = mapOf(PermissionType.PUSH to mapOf(PermissionAction.BROADCAST to PermissionScope.ALL)))

        assertFalse(actual = NavigationRoute.NOTIFICATION.permits(account = without, flags = ClientFlags.value))
        assertTrue(actual = NavigationRoute.NOTIFICATION.permits(account = send, flags = ClientFlags.value))
        assertTrue(actual = NavigationRoute.NOTIFICATION.permits(account = broadcast, flags = ClientFlags.value))
    }

    /** Verifies that routes follow the saved order, with the routes missing from it after the others in their current order, and that unknown names are ignored. */
    @Test
    fun orderedFollowsTheSavedOrder() = runUnitTest {
        val routes = listOf(NavigationRoute.HOME, NavigationRoute.TIME_PUNCH, NavigationRoute.MATERIAL, NavigationRoute.TASK)

        assertEquals(expected = routes, actual = routes.ordered(order = emptyList()))
        assertEquals(
            expected = listOf(NavigationRoute.TASK, NavigationRoute.HOME, NavigationRoute.TIME_PUNCH, NavigationRoute.MATERIAL),
            actual = routes.ordered(order = listOf("TASK", "UNKNOWN", "HOME")),
        )
    }
}
