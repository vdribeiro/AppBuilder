package com.app.builder.data.storage

import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.data.storage.file.ClientConfigsFile
import com.app.builder.data.storage.file.ClientFlagsFile
import com.app.builder.data.storage.file.GameMutesFile
import com.app.builder.data.storage.file.GameScoresFile
import com.app.builder.data.storage.file.HardwarePreferencesFile
import com.app.builder.data.storage.file.NavigationOrderFile
import com.app.builder.data.storage.file.NotificationPreferencesFile
import com.app.builder.data.storage.file.PreferencesFile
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
    /** User scoped preferences. */
    val preferences: PreferencesFile = register(file = PreferencesFile())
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
    /** The hardware each user switched off on this device. */
    val hardwarePreferences: HardwarePreferencesFile = register(file = HardwarePreferencesFile(currentUserKey = preferences))
    /** The order each user put the navigation routes in on this device. */
    val navigationOrder: NavigationOrderFile = register(file = NavigationOrderFile(currentUserKey = preferences))
    /** The notification preferences of each user. */
    val notificationPreferences: NotificationPreferencesFile = register(file = NotificationPreferencesFile())
    /** The best score of each mini-game. */
    val gameScores: GameScoresFile = register(file = GameScoresFile())
    /** The muted mini-games. */
    val gameMutes: GameMutesFile = register(file = GameMutesFile())
    /** Translation preferences. */
    val translationPreferences: ActionBarFile = register(file = ActionBarFile(path = "translation_preferences", currentUserKey = preferences))
    /** Registry preferences. */
    val registryPreferences: ActionBarFile = register(file = ActionBarFile(path = "registry_preferences", currentUserKey = preferences))
    /** User preferences. */
    val userPreferences: ActionBarFile = register(file = ActionBarFile(path = "user_preferences", currentUserKey = preferences))
    /** Time punch preferences. */
    val timePunchPreferences: ActionBarFile = register(file = ActionBarFile(path = "time_punch_preferences", currentUserKey = preferences))
    /** Device location preferences. */
    val deviceLocationPreferences: ActionBarFile = register(file = ActionBarFile(path = "device_location_preferences", currentUserKey = preferences))
    /** Task preferences. */
    val taskPreferences: ActionBarFile = register(file = ActionBarFile(path = "task_preferences", currentUserKey = preferences))
    /** Building preferences. */
    val buildingPreferences: ActionBarFile = register(file = ActionBarFile(path = "building_preferences", currentUserKey = preferences))
    /** Equipment preferences. */
    val equipmentPreferences: ActionBarFile = register(file = ActionBarFile(path = "equipment_preferences", currentUserKey = preferences))
    /** Material preferences. */
    val materialPreferences: ActionBarFile = register(file = ActionBarFile(path = "material_preferences", currentUserKey = preferences))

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
