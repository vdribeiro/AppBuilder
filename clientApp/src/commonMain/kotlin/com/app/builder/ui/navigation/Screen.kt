package com.app.builder.ui.navigation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import androidx.navigation3.runtime.NavKey
import com.app.builder.ui.navigation.easteregg.MiniGame

/**
 * All possible screens in the application.
 * This is used by the navigation component to define the different destinations.
 * Each object or data class represents a distinct screen and can carry arguments required by that screen.
 */
@Serializable
sealed interface Screen: NavKey {
    /** The splash screen shown while the app is initializing. */
    @Serializable
    @SerialName(value = "screen_splash")
    data object Splash: Screen
    /**
     * The screen shown when either a user want to send feedback or an unrecoverable error occurs.
     *
     * @property error true if the user was redirected to this screen because of an error, false if the user actively navigated to this screen.
     */
    @Serializable
    @SerialName(value = "screen_error")
    data class Error(val error: Boolean): Screen
    /** The home screen. */
    @Serializable
    @SerialName(value = "screen_home")
    data object Home: Screen
    /** The dashboard of the current user. */
    @Serializable
    @SerialName(value = "screen_dashboard")
    data object Dashboard: Screen
    /** The login screen. */
    @Serializable
    @SerialName(value = "screen_login")
    data object Login: Screen
    /** The translations screen. */
    @Serializable
    @SerialName(value = "screen_translations")
    data object Translations: Screen
    /** The design section's component catalog. */
    @Serializable
    @SerialName(value = "screen_design_components")
    data object DesignComponents: Screen
    /** The design section's feature catalog. */
    @Serializable
    @SerialName(value = "screen_design_features")
    data object DesignFeatures: Screen
    /** The design section's color catalog. */
    @Serializable
    @SerialName(value = "screen_design_colors")
    data object DesignColors: Screen
    /** The design section's shape catalog. */
    @Serializable
    @SerialName(value = "screen_design_shapes")
    data object DesignShapes: Screen
    /** The design section's typography catalog. */
    @Serializable
    @SerialName(value = "screen_design_typography")
    data object DesignTypography: Screen
    /** The push notifications screen. */
    @Serializable
    @SerialName(value = "screen_push")
    data object Push: Screen
    /** The screen listing the client and server feature flags and configs. */
    @Serializable
    @SerialName(value = "screen_configs")
    data object Configs: Screen
    /** The screen listing all registries. */
    @Serializable
    @SerialName(value = "screen_registry_list")
    data object RegistryList: Screen
    /**
     * The screen showing the details of a single registry.
     *
     * @property uuid The unique identifier of the registry to display.
     */
    @Serializable
    @SerialName(value = "screen_registry_detail")
    data class RegistryDetail(val uuid: String): Screen
    /** The screen showing the reports of the registry. */
    @Serializable
    @SerialName(value = "screen_registry_report")
    data object RegistryReport: Screen
    /** User profile screen. */
    @Serializable
    @SerialName(value = "screen_user_profile")
    data object UserProfile: Screen
    /** The screen where the current user changes their password. */
    @Serializable
    @SerialName(value = "screen_change_password")
    data object ChangePassword: Screen
    /** The screen where the current user sets, changes or removes the PIN of their tag. */
    @Serializable
    @SerialName(value = "screen_change_pin")
    data object ChangePin: Screen
    /** The screen where the current user chooses which notifications are shown. */
    @Serializable
    @SerialName(value = "screen_notification_preferences")
    data object NotificationPreferences: Screen
    /** The screen where the current user chooses the order of the navigation routes on this device. */
    @Serializable
    @SerialName(value = "screen_navigation_order")
    data object NavigationOrder: Screen
    /** The help screen, explaining the status icons and the buttons of the top action bar. */
    @Serializable
    @SerialName(value = "screen_help")
    data object Help: Screen
    /** The screen listing the current user's background jobs on this device that are waiting, running or failed. */
    @Serializable
    @SerialName(value = "screen_jobs")
    data object Jobs: Screen
    /** The hidden screen.  */
    @Serializable
    @SerialName(value = "screen_easter_egg")
    data object EasterEgg: Screen
    /**
     * The screen showing one of the easter eggs.
     *
     * @property game The game to show.
     */
    @Serializable
    @SerialName(value = "screen_easter_egg_game")
    data class EasterEggGame(val game: MiniGame): Screen
    /** The screen rolling the app's credits. */
    @Serializable
    @SerialName(value = "screen_credits")
    data object Credits: Screen
    /** The screen listing all users. */
    @Serializable
    @SerialName(value = "screen_user_list")
    data object UserList: Screen
    /**
     * The screen showing the details of a single user.
     *
     * @property uuid The unique identifier of the user to display.
     * @property new Whether the user is new and not registered yet, opening it in edit mode.
     */
    @Serializable
    @SerialName(value = "screen_user_detail")
    data class UserDetail(val uuid: String, val new: Boolean = false): Screen
    /**
     * The screen showing the login account of a single user.
     *
     * @property uuid The unique identifier of the user the account belongs to.
     */
    @Serializable
    @SerialName(value = "screen_account")
    data class Account(val uuid: String): Screen
    /** The screen listing the device locations. */
    @Serializable
    @SerialName(value = "screen_device_location_list")
    data object DeviceLocationList: Screen
    /**
     * The screen showing the details of a single device location.
     *
     * @property uuid The unique identifier of the device location to display.
     */
    @Serializable
    @SerialName(value = "screen_device_location_detail")
    data class DeviceLocationDetail(val uuid: String): Screen
    /** A screen with nfc scan. */
    @Serializable
    @SerialName(value = "screen_nfc")
    data object NFC: Screen
    /** A screen with a camera. */
    @Serializable
    @SerialName(value = "screen_camera")
    data object Camera: Screen
    /** The screen listing the files the application holds on the device. */
    @Serializable
    @SerialName(value = "screen_device_files")
    data object DeviceFiles: Screen
    /** A screen with audio playback. */
    @Serializable
    @SerialName(value = "screen_audio")
    data object Audio: Screen
    /** The screen listing all tasks. */
    @Serializable
    @SerialName(value = "screen_task_list")
    data object TaskList: Screen
    /**
     * The screen showing the details of a single task.
     *
     * @property uuid The unique identifier of the task to display.
     * @property new Whether the task is new and not stored yet, opening it in edit mode.
     */
    @Serializable
    @SerialName(value = "screen_task_detail")
    data class TaskDetail(val uuid: String, val new: Boolean = false): Screen
    /** The screen listing all files. */
    @Serializable
    @SerialName(value = "screen_file_list")
    data object FileList: Screen
    /**
     * The screen showing the details of a single file.
     *
     * @property uuid The unique identifier of the file to display.
     */
    @Serializable
    @SerialName(value = "screen_file_detail")
    data class FileDetail(val uuid: String): Screen
    /** The screen listing the time punches. */
    @Serializable
    @SerialName(value = "screen_time_punch_list")
    data object TimePunchList: Screen
    /**
     * The screen showing the details of a single time punch.
     *
     * @property uuid The unique identifier of the time punch to display.
     * @property new Whether the time punch is new and not stored yet, opening it in edit mode.
     */
    @Serializable
    @SerialName(value = "screen_time_punch_detail")
    data class TimePunchDetail(val uuid: String, val new: Boolean = false): Screen
    /** The screen showing the working hours report, computed from the time punches. */
    @Serializable
    @SerialName(value = "screen_time_punch_report")
    data object TimePunchReport: Screen
    /** The screen listing all equipments. */
    @Serializable
    @SerialName(value = "screen_equipment_list")
    data object EquipmentList: Screen
    /**
     * The screen showing the details of a single equipment.
     *
     * @property uuid The unique identifier of the equipment to display.
     * @property new Whether the equipment is new and not stored yet, opening it in edit mode.
     */
    @Serializable
    @SerialName(value = "screen_equipment_detail")
    data class EquipmentDetail(val uuid: String, val new: Boolean = false): Screen
    /** The screen listing all buildings. */
    @Serializable
    @SerialName(value = "screen_building_list")
    data object BuildingList: Screen
    /**
     * The screen showing the details of a single building.
     *
     * @property uuid The unique identifier of the building to display.
     * @property new Whether the building is new and not stored yet, opening it in edit mode.
     */
    @Serializable
    @SerialName(value = "screen_building_detail")
    data class BuildingDetail(val uuid: String, val new: Boolean = false): Screen
    /** The screen listing all materials. */
    @Serializable
    @SerialName(value = "screen_material_list")
    data object MaterialList: Screen
    /**
     * The screen showing the details of a single material.
     *
     * @property uuid The unique identifier of the material to display.
     * @property new Whether the material is new and not stored yet, opening it in edit mode.
     */
    @Serializable
    @SerialName(value = "screen_material_detail")
    data class MaterialDetail(val uuid: String, val new: Boolean = false): Screen
}
