package com.app.builder.ui.component.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.Account
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class NavigationRouteTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(buildings = true, equipments = true, materials = true, users = true, tasks = true, timePunches = true, registries = true, home = true, design = true, translations = true) }
    }

    /** Verifies that without an account there are no routes to open. */
    @Test
    fun noAccount() = runUnitTest {
        assertEquals(expected = emptyList(), actual = permittedRoutes(account = null, flags = ClientFlags.value))
    }

    /** Verifies that an account with every permission opens every domain route, in display order. */
    @Test
    fun everyPermission() = runUnitTest {
        val routes = permittedRoutes(account = FakeData.adminAccount, flags = ClientFlags.value)

        assertEquals(
            expected = listOf(NavigationRoute.HOME, NavigationRoute.TIME_PUNCH, NavigationRoute.MATERIAL, NavigationRoute.EQUIPMENT, NavigationRoute.BUILDING, NavigationRoute.USER, NavigationRoute.TASK, NavigationRoute.REGISTRY),
            actual = routes.filter { it.section == NavigationSection.MAIN })
        assertTrue(actual = NavigationRoute.CONFIG in routes)
        assertTrue(actual = NavigationRoute.TRANSLATION in routes)
    }

    /** Verifies that an account without any permission still opens the time punch and registry routes. */
    @Test
    fun timePunchNeedsNoPermission() = runUnitTest {
        val routes = permittedRoutes(account = FakeData.account.copy(permissions = emptyMap()), flags = ClientFlags.value)

        assertEquals(expected = listOf(NavigationRoute.HOME, NavigationRoute.TIME_PUNCH, NavigationRoute.REGISTRY), actual = routes.filter { it.section == NavigationSection.MAIN })
    }

    /** Verifies that an account without any permission opens the registry route while the registries flag is on, and not while it is off. */
    @Test
    fun registryNeedsNoPermission() = runUnitTest {
        val account = FakeData.account.copy(permissions = emptyMap())
        assertTrue(actual = NavigationRoute.REGISTRY in permittedRoutes(account = account, flags = ClientFlags.value))

        ClientFlags.set { it.copy(registries = false) }
        assertFalse(actual = NavigationRoute.REGISTRY in permittedRoutes(account = account, flags = ClientFlags.value))
    }

    /** Verifies that an account without any permission opens the device location route while the device locations flag is on, and not while it is off. */
    @Test
    fun deviceLocationNeedsNoPermission() = runUnitTest {
        val account = FakeData.account.copy(permissions = emptyMap())

        ClientFlags.set { it.copy(deviceLocations = true) }
        assertTrue(actual = NavigationRoute.DEVICE_LOCATION in permittedRoutes(account = account, flags = ClientFlags.value))

        ClientFlags.set { it.copy(deviceLocations = false) }
        assertFalse(actual = NavigationRoute.DEVICE_LOCATION in permittedRoutes(account = account, flags = ClientFlags.value))
    }

    /** Verifies that a route whose client feature flag is off is left out, even with the permission. */
    @Test
    fun featureFlagOff() = runUnitTest {
        ClientFlags.set { it.copy(tasks = false, timePunches = false, equipments = false, materials = false, buildings = false, design = false) }

        val routes = permittedRoutes(account = FakeData.adminAccount, flags = ClientFlags.value)

        assertFalse(actual = NavigationRoute.TASK in routes)
        assertFalse(actual = NavigationRoute.TIME_PUNCH in routes)
        assertFalse(actual = NavigationRoute.EQUIPMENT in routes)
        assertFalse(actual = NavigationRoute.MATERIAL in routes)
        assertFalse(actual = NavigationRoute.BUILDING in routes)
        assertTrue(actual = routes.none { it.section == NavigationSection.DESIGN })
    }

    /** Verifies that the camera, audio and device files routes need only their client feature flags. */
    @Test
    fun hardwareRoutesNeedNoPermission() = runUnitTest {
        val account = FakeData.account.copy(permissions = emptyMap())

        ClientFlags.set { it.copy(camera = true, audio = true, deviceFiles = true) }
        val routes = permittedRoutes(account = account, flags = ClientFlags.value)
        assertTrue(actual = NavigationRoute.CAMERA in routes)
        assertTrue(actual = NavigationRoute.AUDIO in routes)
        assertTrue(actual = NavigationRoute.DEVICE_FILE in routes)

        ClientFlags.set { it.copy(camera = false, audio = false, deviceFiles = false) }
        assertTrue(actual = permittedRoutes(account = account, flags = ClientFlags.value).none { it == NavigationRoute.CAMERA || it == NavigationRoute.AUDIO || it == NavigationRoute.DEVICE_FILE })
    }

    /** Verifies that the configs, translations, notifications and NFC routes are opened only with a permission on their permission type. */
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
            val with = FakeData.account.copy(permissions = mapOf(permissionType to Permission.READ))

            assertFalse(actual = route in permittedRoutes(account = without, flags = ClientFlags.value), message = route.name)
            assertTrue(actual = route in permittedRoutes(account = with, flags = ClientFlags.value), message = route.name)
        }
    }

    /**
     * Resolves the routes the given account can open, as [NavigationRoute.permits] decides it.
     *
     * @param account The current user's account, or `null` when no user is signed in.
     * @param flags The client feature flags.
     * @return The routes the account can open, in display order, or none without an account.
     */
    private fun permittedRoutes(account: Account?, flags: ClientFlags): ImmutableList<NavigationRoute> =
        NavigationRoute.entries.filter { it.permits(account = account, flags = flags) }.toPersistentList()
}
