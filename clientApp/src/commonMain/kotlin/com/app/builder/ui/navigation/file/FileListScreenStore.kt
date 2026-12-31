package com.app.builder.ui.navigation.file

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import androidx.compose.runtime.snapshotFlow
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.file.FileUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.feature.file.filtered
import com.app.builder.ui.feature.file.named
import com.app.builder.ui.feature.file.toFileProperties
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the file list, combining files with their owners and the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial file list state.
 * @property router The router used for navigation.
 * @property fileUseCases Use cases used to observe, sync and add the files.
 * @property userUseCases Use cases used to observe the users owning the files.
 * @property authenticationUseCases Use cases used to observe the current user.
 */
class FileListScreenStore(
    state: FileListScreenState,
    private val router: Router,
    private val fileUseCases: FileUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases
): Store<FileListScreenState, FileListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: FileListScreenState, action: FileListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is FileListScreenAction.SelectFile -> selectFile(action = action)
            FileListScreenAction.SyncFiles -> syncFiles()
            is FileListScreenAction.AddFile -> addPickedFile(state = state, action = action)
            FileListScreenAction.DismissMessage -> updateState { it.copy(message = null) }
        }
    }

    /**
     * Observes files with the names of their owners and keeps the displayed list in sync.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val filesFlow = fileUseCases.observeFiles().toStateFlow(initialValue = emptyList())
        val usersFlow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList())
        val currentUserFlow = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        val actionBarDataFlow = AppFile.filePreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow { (router.backStack.lastOrNull { it is Screen.FileDetail } as? Screen.FileDetail)?.uuid }
            .distinctUntilChanged()
        launch(id = "selectedFile") {
            selectedUuidFlow.collect { uuid -> updateState { it.copy(openFileUuid = uuid, selectedFileUuid = uuid ?: it.selectedFileUuid) } }
        }

        val namedFilesFlow = combine(
            flow = filesFlow,
            flow2 = usersFlow,
            flow3 = currentUserFlow
        ) { files, users, currentUser ->
            files.named(users = users, currentUser = currentUser)
        }

        combine(
            flow = namedFilesFlow,
            flow2 = actionBarDataFlow,
            flow3 = currentUserFlow,
        ) { files, actionBarData, currentUser ->
            Triple(first = files, second = actionBarData, third = currentUser)
        }.mapLatest { [files, actionBarData, currentUser] ->
            files.filtered(actionBarData = actionBarData, userUuid = currentUser?.uuid).toPersistentList() to actionBarData.visibleProperties.toFileProperties()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterFiles") { [files, visibleProperties] ->
                updateState { it.copy(files = files, visibleProperties = visibleProperties) }
                AppFile.filePreferences.saveCount(count = files.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Navigates to the detail screen of the selected file.
     *
     * @param action Action carrying the UUID of the selected file.
     * @return The [Job] representing this execution.
     */
    private fun selectFile(action: FileListScreenAction.SelectFile): Job = launch(id = "selectFile") {
        router.navigate(screen = Screen.FileDetail(uuid = action.fileUuid), option = Router.NavOption.REPLACE_LAST)
    }

    /**
     * Adds the picked file and opens its detail screen, or tells why it was not added. Does nothing while another file is being added.
     *
     * @param state The state when the file was picked.
     * @param action Action carrying the picked file.
     * @return The [Job] representing this execution, or `null` while another file is being added.
     */
    private fun addPickedFile(state: FileListScreenState, action: FileListScreenAction.AddFile): Job? {
        if (state.adding) return null
        return launch(id = "addFile") {
            updateState { it.copy(adding = true) }
            val message = addFile(file = action.file, fileUseCases = fileUseCases, router = router)
            updateState { it.copy(adding = false, message = message) }
        }
    }

    /**
     * Requests a files sync, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun syncFiles(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "syncFiles") {
            fileUseCases.syncFiles()
        }
    }

    companion object {
        private const val TAG = "FileListScreenStore"
    }
}
