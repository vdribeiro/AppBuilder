package com.app.builder.ui.component.navigation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.Account
import com.app.builder.domain.PermissionType

/** The sections of the navigation bar, each showing its own routes. */
enum class NavigationSection {
    /** The app's domain features. */
    MAIN,
    /** The app's capabilities and configurations. */
    SYSTEM,
    /** The design system's catalog. */
    DESIGN
}

/**
 * Navigation routes, in display order.
 *
 * @property section The section of the navigation bar showing the route.
 * @property permissionType The permission type the account needs any permission on to open the route, or `null` when none is needed.
 * @property enabled Whether the client feature flags enable the route.
 */
enum class NavigationRoute(
    val section: NavigationSection,
    val permissionType: PermissionType? = null,
    val enabled: (ClientFlags) -> Boolean,
) {
    HOME(section = NavigationSection.MAIN, enabled = { it.home }),
    TIME_PUNCH(section = NavigationSection.MAIN, enabled = { it.timePunches }),
    MATERIAL(section = NavigationSection.MAIN, permissionType = PermissionType.MATERIAL, enabled = { it.materials }),
    EQUIPMENT(section = NavigationSection.MAIN, permissionType = PermissionType.EQUIPMENT, enabled = { it.equipments }),
    BUILDING(section = NavigationSection.MAIN, permissionType = PermissionType.BUILDING, enabled = { it.buildings }),
    USER(section = NavigationSection.MAIN, permissionType = PermissionType.USER, enabled = { it.users }),
    TASK(section = NavigationSection.MAIN, permissionType = PermissionType.TASK, enabled = { it.tasks }),
    DEVICE_LOCATION(section = NavigationSection.MAIN, enabled = { it.deviceLocations }),
    REGISTRY(section = NavigationSection.MAIN, enabled = { it.registries }),

    CONFIG(section = NavigationSection.SYSTEM, permissionType = PermissionType.CONFIG, enabled = { true }),
    TRANSLATION(section = NavigationSection.SYSTEM, permissionType = PermissionType.TRANSLATION, enabled = { it.translations }),
    NOTIFICATION(section = NavigationSection.SYSTEM, permissionType = PermissionType.NOTIFICATION, enabled = { it.notifications }),
    NFC(section = NavigationSection.SYSTEM, permissionType = PermissionType.NFC, enabled = { it.nfc }),
    CAMERA(section = NavigationSection.SYSTEM, enabled = { it.camera }),
    AUDIO(section = NavigationSection.SYSTEM, enabled = { it.audio }),
    DEVICE_FILE(section = NavigationSection.SYSTEM, enabled = { it.deviceFiles }),

    DESIGN_COLORS(section = NavigationSection.DESIGN, enabled = { it.design }),
    DESIGN_SHAPES(section = NavigationSection.DESIGN, enabled = { it.design }),
    DESIGN_TYPOGRAPHY(section = NavigationSection.DESIGN, enabled = { it.design }),
    DESIGN_COMPONENTS(section = NavigationSection.DESIGN, enabled = { it.design });

    /**
     * Checks if the given account can open this route: the [enabled] flags must allow it and, when the route has a [permissionType], the account must have a permission on it.
     *
     * @param account The current user's account, or `null` when no user is signed in.
     * @param flags The client feature flags.
     * @return `true` if the account can open the route, `false` otherwise or without an account.
     */
    fun permits(account: Account?, flags: ClientFlags): Boolean =
        !(account == null || !enabled(flags)) && (permissionType == null || account.permissions[permissionType] != null)
}

/**
 * Resolves the routes the given account can open, as [NavigationRoute.permits] decides it.
 *
 * @param account The current user's account, or `null` when no user is signed in.
 * @param flags The client feature flags.
 * @return The routes the account can open, in display order, or none without an account.
 */
fun permittedRoutes(account: Account?, flags: ClientFlags): ImmutableList<NavigationRoute> =
    NavigationRoute.entries.filter { it.permits(account = account, flags = flags) }.toPersistentList()
