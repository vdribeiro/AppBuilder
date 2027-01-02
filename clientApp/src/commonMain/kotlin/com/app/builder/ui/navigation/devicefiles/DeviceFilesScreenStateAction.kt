package com.app.builder.ui.navigation.devicefiles

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.ui.component.list.DeviceFileItem

/** Actions that can be dispatched to a device files store. */
sealed interface DeviceFilesScreenAction {
    /** Reloads the files held in the application's directories. */
    data object Refresh: DeviceFilesScreenAction
    /**
     * Hands a file over to the platform's default handler for its type, unless it is a system file.
     *
     * @param path The absolute path of the file to open.
     */
    data class OpenFile(val path: String): DeviceFilesScreenAction
    /**
     * Sets the file waiting for the user to confirm its deletion.
     *
     * @param file The file to ask about, or `null` to stop asking.
     */
    data class ChangeDeleting(val file: DeviceFileItem?): DeviceFilesScreenAction
    /** Deletes the file waiting for confirmation, unless it is a system file. */
    data object DeleteFile: DeviceFilesScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: DeviceFilesScreenAction
}

/**
 * State of the device files screen, holding the files found in the application's directories.
 *
 * @property files The files of the cache directory and of the data directory, newest first.
 * @property deleting The file waiting for the user to confirm its deletion, or null when none is.
 * @property message Message shown to the user, or null when there is nothing to report.
 */
data class DeviceFilesScreenState(
    val files: ImmutableList<DeviceFileItem> = persistentListOf(),
    val deleting: DeviceFileItem? = null,
    val message: String? = null
)
