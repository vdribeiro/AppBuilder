package com.app.builder.ui.navigation.file

import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.ExportResult
import com.app.builder.data.storage.exportContent
import com.app.builder.data.storage.openFile
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.file.FileUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.feature.file.toFileItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the File Detail Screen, observing the file and the usernames while viewing it, applying, saving and discarding edits while editing it, and opening and downloading its content.
 *
 * @param state Initial File Detail Screen state.
 * @property router The router used for navigation.
 * @property fileUseCases Use cases used to observe and save the file, get its content and add other files.
 * @property userUseCases Use cases used to observe the users that can own the file.
 * @property authenticationUseCases Use cases used to observe the current user.
 * @property fileUuid UUID of the file being displayed.
 */
class FileDetailScreenStore(
    state: FileDetailScreenState,
    private val router: Router,
    private val fileUseCases: FileUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val fileUuid: String
): Store<FileDetailScreenState, FileDetailScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Observes the usernames and the file with [fileUuid], ignoring its changes while it's being edited.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = fileUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid file uuid")
            return@launch
        }

        combine(
            flow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList()),
            flow2 = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        ) { users, currentUser ->
            (users + listOfNotNull(currentUser)).associate { it.uuid to it.name }.toImmutableMap()
        }.observe(id = "userNames") { userNames ->
            updateState { it.copy(userNames = userNames).refreshed() }
        }

        fileUseCases.observeFile(uuid = uuid).observe(id = "file") { file ->
            val available = file != null && fileUseCases.hasContent(file = file)
            updateState { (if (it.editing) it else it.withFile(file = file)).copy(available = available) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: FileDetailScreenState, action: FileDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is FileDetailScreenAction.ChangeName -> updateState { it.edited { file -> file.copy(name = action.name) } }
            is FileDetailScreenAction.ChangePublic -> updateState { it.edited { file -> file.copy(public = action.public) } }
            FileDetailScreenAction.Edit -> updateState { it.copy(editing = true) }
            FileDetailScreenAction.Save -> save(state = state)
            FileDetailScreenAction.Cancel -> cancel(state = state)
            FileDetailScreenAction.Delete -> delete(state = state)
            FileDetailScreenAction.Restore -> restore(state = state)
            FileDetailScreenAction.Open -> open(state = state)
            FileDetailScreenAction.Download -> download(state = state)
            is FileDetailScreenAction.AddFile -> addPickedFile(state = state, action = action)
            FileDetailScreenAction.DismissMessage -> updateState { it.copy(message = null) }
        }
    }

    /**
     * Saves the edited file and stops editing it, or keeps editing it while its name is blank.
     *
     * @param state File Detail Screen state at the time the save was requested.
     * @return The [Job] representing this execution.
     */
    private fun save(state: FileDetailScreenState): Job = launch(id = "save") {
        val file = state.item?.file?.copy(modifiedAt = now()) ?: return@launch
        if (file.name.isBlank()) return@launch
        fileUseCases.upsertFile(file = file)
        updateState { it.copy(editing = false).withFile(file = file) }
    }

    /**
     * Discards the edits, then reloads the stored file and stops editing it.
     *
     * @param state File Detail Screen state at the time the cancel was requested.
     * @return The [Job] representing this execution.
     */
    private fun cancel(state: FileDetailScreenState): Job = launch(id = "cancel") {
        val file = state.item?.let { fileUseCases.observeFile(uuid = it.file.uuid).firstOrNull() }
        updateState { it.copy(editing = false).withFile(file = file) }
    }

    /**
     * Soft deletes the file by setting its deletion and modification times, then leaves the screen.
     *
     * @param state File Detail Screen state at the time the delete was requested.
     * @return The [Job] representing this execution.
     */
    private fun delete(state: FileDetailScreenState): Job = launch(id = "delete") {
        val now = now()
        val file = state.item?.file?.copy(deletedAt = now, modifiedAt = now)
        file?.let { fileUseCases.upsertFile(file = it) }
        router.back()
    }

    /**
     * Clears the deletion of the file, so it is active again, and keeps viewing it.
     *
     * @param state File Detail Screen state at the time the restore was requested.
     * @return The [Job] representing this execution.
     */
    private fun restore(state: FileDetailScreenState): Job = launch(id = "restore") {
        val file = state.item?.file?.copy(deletedAt = null, modifiedAt = now()) ?: return@launch
        fileUseCases.upsertFile(file = file)
        updateState { it.withFile(file = file) }
    }

    /**
     * Gets the content of the file and opens it in another app, telling when either fails. Does nothing while the content is being opened or downloaded.
     *
     * @param state File Detail Screen state at the time the open was requested.
     * @return The [Job] representing this execution, or `null` when there is nothing to do.
     */
    private fun open(state: FileDetailScreenState): Job? {
        val file = state.item?.file
        if (file == null || state.opening || state.downloading) return null
        return launch(id = "open") {
            updateState { it.copy(opening = true) }
            val path = fileUseCases.getContent(file = file)
            val message = when {
                path == null -> "file_unable_to_download"
                !openFile(path = path) -> "file_unable_to_open"
                else -> null
            }
            updateState { it.copy(opening = false, message = message) }
        }
    }

    /**
     * Gets the content of the file and saves a copy of it outside the application, telling how it went unless the system does. Does nothing while the content is being opened or downloaded.
     *
     * @param state File Detail Screen state at the time the download was requested.
     * @return The [Job] representing this execution, or `null` when there is nothing to do.
     */
    private fun download(state: FileDetailScreenState): Job? {
        val file = state.item?.file
        if (file == null || state.opening || state.downloading) return null
        return launch(id = "download") {
            updateState { it.copy(downloading = true) }
            val result = fileUseCases.getContent(file = file)?.let { exportContent(path = it, contentType = file.contentType) }
            val message = when (result) {
                ExportResult.SAVED -> "file_downloaded"
                ExportResult.HANDED_OVER -> null
                ExportResult.FAILED, null -> "file_unable_to_download"
            }
            updateState { it.copy(downloading = false, message = message) }
        }
    }

    /**
     * Adds the picked file and opens its detail screen, or tells why it was not added. Does nothing while another file is being added.
     *
     * @param state The state when the file was picked.
     * @param action Action carrying the picked file.
     * @return The [Job] representing this execution, or `null` while another file is being added.
     */
    private fun addPickedFile(state: FileDetailScreenState, action: FileDetailScreenAction.AddFile): Job? {
        if (state.adding) return null
        return launch(id = "addFile") {
            updateState { it.copy(adding = true) }
            val message = addFile(file = action.file, fileUseCases = fileUseCases, router = router)
            updateState { it.copy(adding = false, message = message) }
        }
    }

    /**
     * Applies an edit to the file of this state.
     *
     * @param edit Returns the edited file.
     * @return This state with the edited file, or unchanged when it has no file.
     */
    private fun FileDetailScreenState.edited(edit: (FileMetadata) -> FileMetadata): FileDetailScreenState = item?.let { withFile(file = edit(it.file)) } ?: this

    /**
     * Builds the item of this state again, with the owner name of its current file.
     *
     * @return This state with its item built again.
     */
    private fun FileDetailScreenState.refreshed(): FileDetailScreenState = withFile(file = item?.file)

    /**
     * Sets the file of this state, naming its owner from [FileDetailScreenState.userNames].
     *
     * @param file The file, or `null` for none.
     * @return This state with the item of the file.
     */
    private fun FileDetailScreenState.withFile(file: FileMetadata?): FileDetailScreenState = copy(
        item = file?.let { it.toFileItem(userName = userNames[it.userUuid]) }
    )

    companion object {
        private const val TAG = "FileDetailScreenStore"
    }
}
