package com.app.builder.ui.navigation.file

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.platform.OS
import com.app.builder.core.platform.platform
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.isOpenable
import com.app.builder.domain.EntityType
import com.app.builder.domain.file.FileMetadata
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.file.FileCard
import com.app.builder.ui.feature.file.FileItem
import com.app.builder.ui.file.rememberFilePicker
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing File Detail Screen, showing a single file, editing its name and whether it is public, and opening and downloading its content.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The file filters shared by every file screen, shown when the file list is beside this screen.
 * @param store Provides the file detail state and receives its actions.
 */
@Composable
fun FileDetailScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    store: Store<FileDetailScreenState, FileDetailScreenAction>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val file = state.item?.file
    val deleted = file?.deletedAt != null
    val hasContent = state.available && !state.editing && !deleted

    val router = LocalRouter.current
    val splitScreen = LocalSplitScreen.current

    val pickFile = rememberFilePicker { store.send(action = FileDetailScreenAction.AddFile(file = it)) }

    Screen(
        onBackClick = { router.back() },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore.takeIf { splitScreen },
                entityType = EntityType.FILE,
                ownerUuid = file?.userUuid,
                deleted = deleted,
                onAddClick = if (splitScreen && !state.editing && !state.adding) pickFile else null,
                onEditClick = if (file != null && !state.editing && !deleted) {
                    { store.send(action = FileDetailScreenAction.Edit) }
                } else null,
                onSaveClick = if (state.editing) {
                    { store.send(action = FileDetailScreenAction.Save) }
                } else null,
                onCancelClick = if (state.editing) {
                    { store.send(action = FileDetailScreenAction.Cancel) }
                } else null,
                onDeleteClick = if (file != null && !state.editing) {
                    { store.send(action = if (it) FileDetailScreenAction.Delete else FileDetailScreenAction.Restore) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.FILE) },
        snackbarHost = {
            state.message?.let {
                Snackbar(message = getTranslation(key = it), onDismiss = { store.send(action = FileDetailScreenAction.DismissMessage) })
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(state = rememberScrollState())) {
            FileCard(
                item = state.item,
                enabled = file != null && state.editing,
                onNameChange = { store.send(action = FileDetailScreenAction.ChangeName(name = it)) },
                onPublicChange = { store.send(action = FileDetailScreenAction.ChangePublic(public = it)) },
                opening = state.opening,
                downloading = state.downloading,
                onOpenClick = if (hasContent && platform.os != OS.Web && isOpenable(name = file?.name.orEmpty())) {
                    { store.send(action = FileDetailScreenAction.Open) }
                } else null,
                onDownloadClick = if (hasContent) {
                    { store.send(action = FileDetailScreenAction.Download) }
                } else null,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun FileDetailScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "file_name" to "Name",
            "file_public" to "Public",
            "file_size" to "Size",
            "file_content_type" to "Type",
            "file_user_name" to "User Name",
            "file_open" to "Open",
            "file_download" to "Download"
        )
    )
    FileDetailScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        store = previewStore(
            initialState = FileDetailScreenState(
                item = FileItem(file = FileMetadata(name = "Boiler.jpg", contentType = "image/jpeg", userUuid = uuid()), size = "1.2 MB", userName = "Vitor Ribeiro"),
                available = true
            )
        )
    )
}
