package com.app.builder.data.storage

import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.data.storage.file.ClientConfigsFile
import com.app.builder.data.storage.file.ClientFlagsFile
import com.app.builder.data.storage.file.CurrentUserFile
import com.app.builder.data.storage.file.DevicePreferencesFile
import com.app.builder.data.storage.file.GamesFile
import com.app.builder.data.storage.file.NotificationPreferencesFile
import com.app.builder.data.storage.file.ServerConfigsFile
import com.app.builder.data.storage.file.ServerFlagsFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.data.storage.file.ThemeFile

/** The index of every file in this module. Each file is registered as it is created, so [all] and [actionBarFiles] hold every one of them. */
object AppFile {

    /** Every file in this module. */
    val all: List<StorageFile<*>>
        field = mutableListOf<StorageFile<*>>()

    /** Every screen preferences file in this module. */
    val actionBarFiles: List<ActionBarFile>
        field = mutableListOf<ActionBarFile>()

    /** Theme preferences. */
    val theme: ThemeFile = register(file = ThemeFile())
    /** The user currently authenticated on this device. */
    val currentUser: CurrentUserFile = register(file = CurrentUserFile())
    /** Delta sync watermarks. */
    val sync: SyncFile = register(file = SyncFile())
    /** Client feature flags. */
    val clientFlags: ClientFlagsFile = register(file = ClientFlagsFile())
    /** Client configs. */
    val clientConfigs: ClientConfigsFile = register(file = ClientConfigsFile())
    /** Server feature flags. */
    val serverFlags: ServerFlagsFile = register(file = ServerFlagsFile())
    /** Server configs. */
    val serverConfigs: ServerConfigsFile = register(file = ServerConfigsFile())
    /** The preferences each user set on this device. */
    val devicePreferences: DevicePreferencesFile = register(file = DevicePreferencesFile(currentUserKey = currentUser))
    /** The notification preferences of each user. */
    val notificationPreferences: NotificationPreferencesFile = register(file = NotificationPreferencesFile())
    /** The best score of each mini-game and the muted mini-games. */
    val games: GamesFile = register(file = GamesFile())
    /** Translation preferences. */
    val translationPreferences: ActionBarFile = register(file = ActionBarFile(path = "translation_preferences", currentUserKey = currentUser))
    /** Registry preferences. */
    val registryPreferences: ActionBarFile = register(file = ActionBarFile(path = "registry_preferences", currentUserKey = currentUser))
    /** User preferences. */
    val userPreferences: ActionBarFile = register(file = ActionBarFile(path = "user_preferences", currentUserKey = currentUser))
    /** Time punch preferences. */
    val timePunchPreferences: ActionBarFile = register(file = ActionBarFile(path = "time_punch_preferences", currentUserKey = currentUser))
    /** Device location preferences. */
    val deviceLocationPreferences: ActionBarFile = register(file = ActionBarFile(path = "device_location_preferences", currentUserKey = currentUser))
    /** Task preferences. */
    val taskPreferences: ActionBarFile = register(file = ActionBarFile(path = "task_preferences", currentUserKey = currentUser))
    /** Building preferences. */
    val buildingPreferences: ActionBarFile = register(file = ActionBarFile(path = "building_preferences", currentUserKey = currentUser))
    /** Equipment preferences. */
    val equipmentPreferences: ActionBarFile = register(file = ActionBarFile(path = "equipment_preferences", currentUserKey = currentUser))
    /** Material preferences. */
    val materialPreferences: ActionBarFile = register(file = ActionBarFile(path = "material_preferences", currentUserKey = currentUser))

    /**
     * Registers a file in [all].
     *
     * @param file The file to register.
     * @return The [file].
     */
    private fun <F: StorageFile<*>> register(file: F): F = file.also { all += it }

    /**
     * Registers a list preferences file in [actionBarFiles], and its file in [all].
     *
     * @param file The list preferences file to register.
     * @return The [file].
     */
    private fun register(file: ActionBarFile): ActionBarFile = file.also {
        actionBarFiles += it
        all += it.file
    }
}
