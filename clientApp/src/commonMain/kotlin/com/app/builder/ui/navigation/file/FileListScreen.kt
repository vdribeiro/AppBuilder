package com.app.builder.ui.navigation.file

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.domain.EntityType
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.file.FileList
import com.app.builder.ui.file.rememberFilePicker
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing File List Screen, showing the list of files.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The file filters shared by every file screen.
 * @param store Provides the file list state and receives its actions.
 */
@Composable
fun FileListScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    store: Store<FileListScreenState, FileListScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    val pickFile = rememberFilePicker { store.send(action = FileListScreenAction.AddFile(file = it)) }

    LaunchedEffect(Unit) { store.send(action = FileListScreenAction.SyncFiles) }

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                entityType = EntityType.FILE,
                onAddClick = pickFile.takeUnless { state.adding },
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.FILE) },
        snackbarHost = {
            state.message?.let {
                Snackbar(message = getTranslation(key = it), onDismiss = { store.send(action = FileListScreenAction.DismissMessage) })
            }
        },
    ) {
        FileList(
            items = state.files,
            visibleProperties = state.visibleProperties,
            selectedUuid = state.openFileUuid,
            scrollToUuid = state.selectedFileUuid,
            onClick = { store.send(action = FileListScreenAction.SelectFile(fileUuid = it.file.uuid.toString())) }
        )
    }
}

@PreviewLightDark
@Composable
private fun FileListScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "file_name" to "Name",
            "file_not_uploaded" to "Not uploaded yet"
        )
    )
    FileListScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        store = previewStore(initialState = FileListScreenState())
    )
}
