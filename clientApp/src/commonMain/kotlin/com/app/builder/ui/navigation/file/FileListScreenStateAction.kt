package com.app.builder.ui.navigation.file

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.data.storage.PickedFile
import com.app.builder.domain.file.FileMetadata
import com.app.builder.ui.feature.file.FileItem

/** Actions that can be dispatched to a file list store. */
sealed interface FileListScreenAction {
    /**
     * Selects a file, navigating to its detail screen.
     *
     * @param fileUuid UUID of the file that was selected.
     */
    data class SelectFile(val fileUuid: String): FileListScreenAction

    /** Requests a files sync. */
    data object SyncFiles: FileListScreenAction

    /**
     * Adds a file picked on the device and opens it.
     *
     * @param file The picked file.
     */
    data class AddFile(val file: PickedFile): FileListScreenAction

    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: FileListScreenAction
}

/**
 * State of the file list, holding the files to display.
 *
 * @property files Files currently displayed.
 * @property visibleProperties File properties shown on each row.
 * @property openFileUuid UUID of the file whose detail screen is open, or `null` when none is.
 * @property selectedFileUuid UUID of the file selected last, kept after its detail screen closes, or `null` when none was selected.
 * @property adding Whether a picked file is being added.
 * @property message Translation key of the message shown to the user, or `null` when there is nothing to report.
 */
data class FileListScreenState(
    val files: ImmutableList<FileItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<FileMetadata.Property> = persistentSetOf(),
    val openFileUuid: String? = null,
    val selectedFileUuid: String? = null,
    val adding: Boolean = false,
    val message: String? = null,
)
