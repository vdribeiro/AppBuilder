package com.app.builder.ui.navigation.devicefiles

import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.locale.toInstant
import com.app.builder.core.platform.appCachePath
import com.app.builder.core.platform.appDataPath
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.DeviceFile
import com.app.builder.data.storage.deleteCacheFile
import com.app.builder.data.storage.listFiles
import com.app.builder.data.storage.openFile
import com.app.builder.ui.component.list.DeviceFileItem
import com.app.builder.ui.store.Store

/**
 * Store backing the device files screen, listing the application's own files, and handing over to the platform or deleting only the ones it saved for the user in the cache directory.
 *
 * @param state The initial [DeviceFilesScreenState].
 */
class DeviceFilesScreenStore(
    state: DeviceFilesScreenState
): Store<DeviceFilesScreenState, DeviceFilesScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: DeviceFilesScreenState, action: DeviceFilesScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is DeviceFilesScreenAction.Refresh -> setup()
            is DeviceFilesScreenAction.OpenFile -> openDeviceFile(state = state, action = action)
            is DeviceFilesScreenAction.ChangeTab -> updateState { it.copy(tab = action.tab) }
            is DeviceFilesScreenAction.ChangeDeleting -> updateState { it.copy(deleting = action.file) }
            is DeviceFilesScreenAction.DeleteFile -> deleteDeviceFile(file = state.deleting)
            is DeviceFilesScreenAction.DismissMessage -> updateState { it.copy(message = null) }
        }
    }

    /**
     * Lists the files the application saved for the user in its cache directory, and the other files of that directory together with the ones of its data directory, each newest first.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup", context = Dispatcher.IO) {
        Telemetry.info(tag = TAG, message = "Setup")

        val [userFiles, libraryFiles] = listFiles(path = appCachePath).partition { it.isUserFile() }
        val files = userFiles.toDeviceFileItems()
        val systemFiles = (libraryFiles + listFiles(path = appDataPath)).toDeviceFileItems()

        updateState { it.copy(files = files, systemFiles = systemFiles) }
    }

    /**
     * Deletes a file from the cache directory and lists the files again, reporting back when it could not be deleted.
     *
     * @param file The file to delete, or `null` to only stop asking for confirmation.
     * @return The [Job] representing this execution.
     */
    private fun deleteDeviceFile(file: DeviceFileItem?): Job = launch(id = "deleteFile", context = Dispatcher.IO) {
        updateState { it.copy(deleting = null) }
        if (file == null) return@launch
        Telemetry.info(tag = TAG, message = "Delete file ${file.name}")

        val deleted = deleteCacheFile(path = file.path)
        val files = listFiles(path = appCachePath).filter { it.isUserFile() }.toDeviceFileItems()

        updateState { it.copy(files = files, message = if (deleted) null else "device_file_unable_to_delete") }
    }

    /**
     * Converts the files of a directory into the items rendered by the list.
     *
     * @return The [DeviceFileItem] of each file, newest first.
     */
    private fun List<DeviceFile>.toDeviceFileItems(): PersistentList<DeviceFileItem> = sortedByDescending { it.modifiedAt ?: 0L }
        .map { it.toDeviceFileItem() }
        .toPersistentList()

    /**
     * Hands the selected file over to the platform when it is one of the files the application saved for the user, reporting back when it is not or when no handler took it.
     *
     * @param state The state holding the files that can be opened.
     * @param action The action carrying the path of the file to open.
     * @return The [Job] representing this execution.
     */
    private fun openDeviceFile(state: DeviceFilesScreenState, action: DeviceFilesScreenAction.OpenFile): Job = launch(id = "openFile") {
        val opened = state.files.any { it.path == action.path } && openFile(path = action.path)
        updateState { it.copy(message = if (opened) null else "device_file_unable_to_open") }
    }

    /**
     * Converts a [DeviceFile] into the item rendered by the list.
     *
     * @return The [DeviceFileItem] describing this file.
     */
    private fun DeviceFile.toDeviceFileItem(): DeviceFileItem = DeviceFileItem(
        path = path,
        name = name,
        size = size.toReadableSize(),
        modifiedAt = modifiedAt?.toInstant()?.toString()
    )

    /**
     * Formats a size in bytes into the largest unit that keeps it readable.
     *
     * @return The formatted size, such as `1.2 MB`.
     */
    private fun Long.toReadableSize(): String {
        var size = this.toDouble()
        var unit = 0
        while (size >= 1024 && unit < UNITS.lastIndex) {
            size /= 1024
            unit++
        }
        val rounded = (size * 10).toLong() / 10.0
        return "$rounded ${UNITS[unit]}"
    }

    companion object {
        private const val TAG = "DeviceFilesScreenStore"

        /** Size units, from bytes upwards, each one 1024 times the previous. */
        private val UNITS = listOf("B", "KB", "MB", "GB")
    }
}
