package com.app.builder.ui.navigation.file

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import com.app.builder.data.storage.PickedFile
import com.app.builder.ui.feature.file.FileItem

/** Actions supported by the File Detail Screen. */
sealed interface FileDetailScreenAction {
    /**
     * Updates the file's name.
     *
     * @param name The new name value.
     */
    data class ChangeName(val name: String): FileDetailScreenAction
    /**
     * Updates whether every user that reads files can read the file.
     *
     * @param public The new public value.
     */
    data class ChangePublic(val public: Boolean): FileDetailScreenAction
    /** Start editing the current file. */
    data object Edit: FileDetailScreenAction
    /** Save the edited file and stop editing it, unless its name is blank. */
    data object Save: FileDetailScreenAction
    /** Discard the edits, then reload the stored file and stop editing it. */
    data object Cancel: FileDetailScreenAction
    /** Delete the current file. */
    data object Delete: FileDetailScreenAction
    /** Restore the current deleted file. */
    data object Restore: FileDetailScreenAction
    /** Open the content of the current file in another app. */
    data object Open: FileDetailScreenAction
    /** Save a copy of the content of the current file outside the application. */
    data object Download: FileDetailScreenAction
    /**
     * Adds a file picked on the device and opens it.
     *
     * @param file The picked file.
     */
    data class AddFile(val file: PickedFile): FileDetailScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: FileDetailScreenAction
}

/**
 * State of the File Detail Screen.
 *
 * @property item File being viewed or edited, or `null` while it's still loading.
 * @property editing Whether the file is being edited, which stops it from following the stored file.
 * @property userNames Names of the known users by their unique identifier.
 * @property available Whether the file has a content to open or download.
 * @property opening Whether the content is being opened.
 * @property downloading Whether the content is being downloaded.
 * @property adding Whether a picked file is being added.
 * @property message Translation key of the message shown to the user, or `null` when there is nothing to report.
 */
data class FileDetailScreenState(
    val item: FileItem? = null,
    val editing: Boolean = false,
    val userNames: ImmutableMap<Uuid, String> = persistentMapOf(),
    val available: Boolean = false,
    val opening: Boolean = false,
    val downloading: Boolean = false,
    val adding: Boolean = false,
    val message: String? = null,
)
