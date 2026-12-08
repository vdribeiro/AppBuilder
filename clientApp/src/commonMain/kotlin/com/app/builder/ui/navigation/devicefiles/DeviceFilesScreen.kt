package com.app.builder.ui.navigation.devicefiles

import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.list.DeviceFileList
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.core.navigation.Tab
import com.app.builder.ui.core.navigation.Tabs
import com.app.builder.ui.core.overlay.Dialog
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Device Files Screen, listing the files the application holds on the device and opening them with the platform's own handler.
 * The files tab lists the files of the cache directory, each with a button that deletes it once confirmed. The system tab lists the files of the data directory, which cannot be deleted.
 *
 * @param sessionStore The session store shared by every screen.
 * @param store Provides the stored files state and receives its actions.
 */
@Composable
fun DeviceFilesScreen(
    sessionStore: Store<SessionState, Unit>,
    store: Store<DeviceFilesScreenState, DeviceFilesScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    LaunchedEffect(key1 = Unit) { store.send(action = DeviceFilesScreenAction.Refresh) }

    Screen(
        onBackClick = { router.navigate(screen = Screen.Home, option = Router.NavOption.CLEAR) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.DEVICE_FILE) },
        snackbarHost = {
            state.message?.let {
                Snackbar(message = getTranslation(key = it), onDismiss = { store.send(action = DeviceFilesScreenAction.DismissMessage) })
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Tabs(
                modifier = Modifier.testTag(tag = "device_file_tabs"),
                selectedTabIndex = DeviceFilesTab.entries.indexOf(element = state.tab),
                items = DeviceFilesTab.entries.map { entry ->
                    Tab(
                        text = getTranslation(key = entry.translationKey),
                        onClick = { store.send(action = DeviceFilesScreenAction.ChangeTab(tab = entry)) }
                    )
                }.toImmutableList()
            )
            when (state.tab) {
                DeviceFilesTab.FILES -> DeviceFileList(
                    modifier = Modifier.weight(weight = 1f),
                    items = state.files,
                    onClick = { store.send(action = DeviceFilesScreenAction.OpenFile(path = it.path)) },
                    onDelete = { store.send(action = DeviceFilesScreenAction.ChangeDeleting(file = it)) }
                )

                DeviceFilesTab.SYSTEM -> DeviceFileList(
                    modifier = Modifier.weight(weight = 1f),
                    items = state.systemFiles,
                    onClick = { store.send(action = DeviceFilesScreenAction.OpenFile(path = it.path)) }
                )
            }
        }
    }

    state.deleting?.let {
        Dialog(
            modifier = Modifier.testTag(tag = "device_file_delete_dialog"),
            title = getTranslation(key = "device_file_delete_dialog_title"),
            text = it.name,
            confirmText = getTranslation(key = "device_file_delete_dialog_confirm"),
            dismissText = getTranslation(key = "device_file_delete_dialog_cancel"),
            onConfirm = { store.send(action = DeviceFilesScreenAction.DeleteFile) },
            onDismiss = { store.send(action = DeviceFilesScreenAction.ChangeDeleting(file = null)) },
        )
    }
}

@PreviewLightDark
@Composable
private fun DeviceFilesScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "navigation_device_file" to "Files"
        )
    )
    DeviceFilesScreen(
        sessionStore = previewStore(initialState = SessionState()),
        store = previewStore(initialState = DeviceFilesScreenState())
    )
}
