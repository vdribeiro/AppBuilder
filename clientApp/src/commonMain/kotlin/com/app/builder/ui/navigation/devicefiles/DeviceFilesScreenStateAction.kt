package com.app.builder.ui.navigation.devicefiles

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.data.storage.DeviceFile
import com.app.builder.ui.component.list.DeviceFileItem

/** Actions that can be dispatched to a device files store. */
sealed interface DeviceFilesScreenAction {
    /** Reloads the files held in the application's directories. */
    data object Refresh: DeviceFilesScreenAction
    /**
     * Hands a file the application saved for the user over to the platform's default handler for its type.
     *
     * @param path The absolute path of the file to open.
     */
    data class OpenFile(val path: String): DeviceFilesScreenAction
    /**
     * Shows the content of a tab.
     *
     * @param tab The tab to show.
     */
    data class ChangeTab(val tab: DeviceFilesTab): DeviceFilesScreenAction
    /**
     * Sets the file waiting for the user to confirm its deletion.
     *
     * @param file The file to ask about, or `null` to stop asking.
     */
    data class ChangeDeleting(val file: DeviceFileItem?): DeviceFilesScreenAction
    /** Deletes the file waiting for confirmation from the cache directory. */
    data object DeleteFile: DeviceFilesScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: DeviceFilesScreenAction
}

/**
 * The tabs of the device files screen.
 *
 * @property translationKey The translation key of the tab's label.
 */
enum class DeviceFilesTab(val translationKey: String) {
    /** The files the application saved for the user in the cache directory, which can be deleted. */
    FILES(translationKey = "device_file_tab_files"),
    /** The other files of the cache directory and the files of the data directory, which cannot be deleted. */
    SYSTEM(translationKey = "device_file_tab_system")
}

/** The prefixes of the names of the files the application saves for the user in the cache directory. */
private val userFilePrefixes = listOf(
    "photo_",
    "video_"
)

/**
 * Checks if a file of the cache directory was saved by the application for the user, as opposed to one a library keeps there for itself.
 *
 * @return `true` for a user file, `false` otherwise.
 */
internal fun DeviceFile.isUserFile(): Boolean = userFilePrefixes.any { name.startsWith(prefix = it) }

/**
 * State of the device files screen, holding the files found in the application's directories.
 *
 * @property tab The tab shown.
 * @property files Files the application saved for the user in the cache directory, newest first.
 * @property systemFiles The other files of the cache directory and the files of the data directory, newest first.
 * @property deleting The file waiting for the user to confirm its deletion, or null when none is.
 * @property message Message shown to the user, or null when there is nothing to report.
 */
data class DeviceFilesScreenState(
    val tab: DeviceFilesTab = DeviceFilesTab.FILES,
    val files: ImmutableList<DeviceFileItem> = persistentListOf(),
    val systemFiles: ImmutableList<DeviceFileItem> = persistentListOf(),
    val deleting: DeviceFileItem? = null,
    val message: String? = null
)
