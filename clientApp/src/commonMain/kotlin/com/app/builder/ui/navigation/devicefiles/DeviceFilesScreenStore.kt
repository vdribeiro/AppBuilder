package com.app.builder.ui.navigation.devicefiles

import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.locale.toInstant
import com.app.builder.core.platform.appCachePath
import com.app.builder.core.platform.appDataPath
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppDirectory
import com.app.builder.data.storage.DeviceFile
import com.app.builder.data.storage.deleteCacheFile
import com.app.builder.data.storage.deleteFile
import com.app.builder.data.storage.listFiles
import com.app.builder.data.storage.openFile
import com.app.builder.domain.file.toReadableSize
import com.app.builder.ui.component.list.DeviceFileItem
import com.app.builder.ui.component.list.DeviceFileKind
import com.app.builder.ui.store.Store

/**
 * Store backing the device files screen, listing the application's own files, and handing over to the platform or deleting the ones that are not system files.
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
            is DeviceFilesScreenAction.ChangeDeleting -> updateState { it.copy(deleting = action.file) }
            is DeviceFilesScreenAction.DeleteFile -> deleteDeviceFile(state = state)
            is DeviceFilesScreenAction.DismissMessage -> updateState { it.copy(message = null) }
        }
    }

    /**
     * Lists the files of the application's cache and data directories.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup", context = Dispatcher.IO) {
        Telemetry.info(tag = TAG, message = "Setup")

        val files = listDeviceFiles()

        updateState { it.copy(files = files) }
    }

    /**
     * Lists the files of the application's directories by kind.
     * The photos and videos of the camera and the files of [AppDirectory.files] are cache files, and the files of [AppDirectory.uploads] are files.
     * The other files of the cache directory and of the data directory are system files.
     *
     * @return The [DeviceFileItem] of each file, newest first.
     */
    private suspend fun listDeviceFiles(): PersistentList<DeviceFileItem> {
        val downloaded = listFiles(path = AppDirectory.files).map { it.path }.toSet()
        val [cacheFiles, libraryFiles] = listFiles(path = appCachePath).partition { file -> file.path in downloaded || cameraFilePrefixes.any { file.name.startsWith(prefix = it) } }
        val uploadFiles = listFiles(path = AppDirectory.uploads)
        val known = (cacheFiles + libraryFiles + uploadFiles).map { it.path }.toSet()
        val systemFiles = libraryFiles + listFiles(path = appDataPath).filter { it.path !in known }

        val files = cacheFiles.map { it to DeviceFileKind.CACHE } + uploadFiles.map { it to DeviceFileKind.FILE } + systemFiles.map { it to DeviceFileKind.SYSTEM }
        return files.sortedByDescending { it.first.modifiedAt ?: 0L }
            .map { [file, kind] -> file.toDeviceFileItem(kind = kind) }
            .toPersistentList()
    }

    /**
     * Deletes the file waiting for confirmation and lists the files again, reporting back when it is a system file, is no longer listed or could not be deleted.
     *
     * @param state The state holding the file to delete and the files that can be deleted.
     * @return The [Job] representing this execution.
     */
    private fun deleteDeviceFile(state: DeviceFilesScreenState): Job = launch(id = "deleteFile", context = Dispatcher.IO) {
        updateState { it.copy(deleting = null) }
        val file = state.deleting ?: return@launch
        Telemetry.info(tag = TAG, message = "Delete file ${file.name}")

        val deleted = when (state.files.firstOrNull { it.path == file.path }?.kind) {
            DeviceFileKind.CACHE -> deleteCacheFile(path = file.path)
            DeviceFileKind.FILE -> deleteFile(path = file.path)
            DeviceFileKind.SYSTEM, null -> false
        }
        val files = listDeviceFiles()

        updateState { it.copy(files = files, message = if (deleted) null else "device_file_unable_to_delete") }
    }

    /**
     * Hands the selected file over to the platform when it is listed and is not a system file, reporting back when it is not or when no handler took it.
     *
     * @param state The state holding the files that can be opened.
     * @param action The action carrying the path of the file to open.
     * @return The [Job] representing this execution.
     */
    private fun openDeviceFile(state: DeviceFilesScreenState, action: DeviceFilesScreenAction.OpenFile): Job = launch(id = "openFile") {
        val opened = state.files.any { it.path == action.path && it.kind != DeviceFileKind.SYSTEM } && openFile(path = action.path)
        updateState { it.copy(message = if (opened) null else "device_file_unable_to_open") }
    }

    /**
     * Converts a [DeviceFile] into the item rendered by the list.
     *
     * @param kind The kind of file.
     * @return The [DeviceFileItem] describing this file.
     */
    private fun DeviceFile.toDeviceFileItem(kind: DeviceFileKind): DeviceFileItem = DeviceFileItem(
        path = path,
        name = name,
        kind = kind,
        size = size.toReadableSize(),
        modifiedAt = modifiedAt?.toInstant()?.toString()
    )

    companion object {
        private const val TAG = "DeviceFilesScreenStore"

        /** The prefixes of the names of the photos and videos the camera saves in the cache directory. */
        private val cameraFilePrefixes = listOf("photo_", "video_")
    }
}
