package com.app.builder.ui.component.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.AppRegistration
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FilePresent
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatShapes
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material.icons.filled.Task
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.ui.graphics.vector.ImageVector
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.StateHolder
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.shows
import com.app.builder.ui.navigation.Screen

/**
 * The sections of the navigation bar, each showing its own routes.
 *
 * @property text The translation key of the section's title.
 */
enum class NavigationSection(val text: String) {
    /** The app's domain features. */
    MAIN(text = "navigation_app"),
    /** The app's capabilities and configurations. */
    SYSTEM(text = "navigation_system"),
    /** The design system's catalog. */
    DESIGN(text = "navigation_design")
}

/**
 * Navigation routes, in their default display order.
 *
 * @property text The translation key of the label shown for the route.
 * @property icon The icon shown for the route.
 * @property screen The screen the route opens.
 * @property section The section of the navigation bar showing the route.
 * @property permissionType The permission type the account must be able to see to open the route (checked with [shows]), or `null` when the route needs none.
 * @property enabled Whether the client feature flags enable the route.
 */
enum class NavigationRoute(
    val text: String,
    val icon: ImageVector,
    val screen: Screen,
    val section: NavigationSection,
    val permissionType: PermissionType? = null,
    val enabled: (ClientFlags) -> Boolean,
) {
    HOME(text = "navigation_home", icon = Icons.Filled.Home, screen = Screen.Home, section = NavigationSection.MAIN, enabled = { it.home }),
    DASHBOARD(text = "navigation_dashboard", icon = Icons.Filled.Dashboard, screen = Screen.Dashboard, section = NavigationSection.MAIN, enabled = { it.dashboard }),
    TIME_PUNCH(text = "navigation_time_punch", icon = Icons.Filled.Timer, screen = Screen.TimePunchList, section = NavigationSection.MAIN, permissionType = PermissionType.TIME_PUNCH, enabled = { it.timePunches }),
    MATERIAL(text = "navigation_material", icon = Icons.Filled.Inventory2, screen = Screen.MaterialList, section = NavigationSection.MAIN, permissionType = PermissionType.MATERIAL, enabled = { it.materials }),
    EQUIPMENT(text = "navigation_equipment", icon = Icons.Filled.Build, screen = Screen.EquipmentList, section = NavigationSection.MAIN, permissionType = PermissionType.EQUIPMENT, enabled = { it.equipments }),
    BUILDING(text = "navigation_building", icon = Icons.Filled.Apartment, screen = Screen.BuildingList, section = NavigationSection.MAIN, permissionType = PermissionType.BUILDING, enabled = { it.buildings }),
    TASK(text = "navigation_task", icon = Icons.Filled.Task, screen = Screen.TaskList, section = NavigationSection.MAIN, permissionType = PermissionType.TASK, enabled = { it.tasks }),
    FILE(text = "navigation_file", icon = Icons.Filled.FilePresent, screen = Screen.FileList, section = NavigationSection.MAIN, permissionType = PermissionType.FILE, enabled = { it.files }),
    DEVICE_LOCATION(text = "navigation_device_location", icon = Icons.Filled.GpsFixed, screen = Screen.DeviceLocationList, section = NavigationSection.MAIN, permissionType = PermissionType.DEVICE_LOCATION, enabled = { it.deviceLocations }),
    USER(text = "navigation_user", icon = Icons.Filled.AccountCircle, screen = Screen.UserList, section = NavigationSection.MAIN, permissionType = PermissionType.USER, enabled = { true }),
    REGISTRY(text = "navigation_registry", icon = Icons.Filled.AppRegistration, screen = Screen.RegistryList, section = NavigationSection.MAIN, permissionType = PermissionType.REGISTRY, enabled = { it.registries }),

    CONFIG(text = "navigation_config", icon = Icons.Filled.Settings, screen = Screen.Configs, section = NavigationSection.SYSTEM, permissionType = PermissionType.CONFIG, enabled = { true }),
    TRANSLATION(text = "navigation_translation", icon = Icons.Outlined.Translate, screen = Screen.Translations, section = NavigationSection.SYSTEM, permissionType = PermissionType.TRANSLATION, enabled = { it.translations }),
    NOTIFICATION(text = "navigation_push", icon = Icons.Filled.Notifications, screen = Screen.Push, section = NavigationSection.SYSTEM, permissionType = PermissionType.PUSH, enabled = { it.notifications }),
    NFC(text = "navigation_nfc", icon = Icons.Filled.Nfc, screen = Screen.NFC, section = NavigationSection.SYSTEM, permissionType = PermissionType.NFC, enabled = { it.nfc }),
    CAMERA(text = "navigation_camera", icon = Icons.Filled.Camera, screen = Screen.Camera, section = NavigationSection.SYSTEM, enabled = { it.camera }),
    AUDIO(text = "navigation_audio", icon = Icons.Filled.MusicNote, screen = Screen.Audio, section = NavigationSection.SYSTEM, enabled = { it.audio }),
    DEVICE_FILE(text = "navigation_device_file", icon = Icons.Filled.Folder, screen = Screen.DeviceFiles, section = NavigationSection.SYSTEM, permissionType = PermissionType.DEVICE_FILE, enabled = { it.deviceFiles }),

    DESIGN_COLORS(text = "navigation_design_colors", icon = Icons.Filled.Colorize, screen = Screen.DesignColors, section = NavigationSection.DESIGN, permissionType = PermissionType.DESIGN, enabled = { it.design }),
    DESIGN_SHAPES(text = "navigation_design_shapes", icon = Icons.Filled.FormatShapes, screen = Screen.DesignShapes, section = NavigationSection.DESIGN, permissionType = PermissionType.DESIGN, enabled = { it.design }),
    DESIGN_TYPOGRAPHY(text = "navigation_design_typography", icon = Icons.Filled.FontDownload, screen = Screen.DesignTypography, section = NavigationSection.DESIGN, permissionType = PermissionType.DESIGN, enabled = { it.design }),
    DESIGN_COMPONENTS(text = "navigation_design_components", icon = Icons.Filled.SettingsInputComponent, screen = Screen.DesignComponents, section = NavigationSection.DESIGN, permissionType = PermissionType.DESIGN, enabled = { it.design }),
    DESIGN_FEATURES(text = "navigation_design_features", icon = Icons.Filled.Widgets, screen = Screen.DesignFeatures, section = NavigationSection.DESIGN, permissionType = PermissionType.DESIGN, enabled = { it.design });

    /**
     * Checks if the given account can open this route. The [enabled] flags must allow it and, when the route has a [permissionType], the account must be able to see that type (checked with [shows]).
     *
     * @param account The current user's account, or `null` when no user is signed in.
     * @param flags The client feature flags.
     * @return `true` if the account can open the route, `false` otherwise or without an account.
     */
    fun permits(account: Account?, flags: ClientFlags): Boolean =
        !(account == null || !enabled(flags)) && (permissionType == null || account.permissions.shows(permissionType = permissionType))
}

/** Holds the route names the current user put the navigation routes in on this device, empty for the default order. */
object NavigationOrder: StateHolder<List<String>>(initialValue = emptyList())

/**
 * Puts the routes named in [order] first, in that order, followed by the other routes in the order they are in this list.
 *
 * @param order The route names, in display order.
 * @return The sorted routes.
 */
internal fun List<NavigationRoute>.ordered(order: List<String>): List<NavigationRoute> =
    sortedBy { route -> order.indexOf(element = route.name).takeIf { it >= 0 } ?: order.size }
