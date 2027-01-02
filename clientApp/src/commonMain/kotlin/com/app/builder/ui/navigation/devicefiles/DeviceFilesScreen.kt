package com.app.builder.ui.navigation.devicefiles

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
import com.app.builder.ui.core.overlay.Dialog
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Device Files Screen, listing the files the application holds on the device, each with the icon of its kind.
 * A file opens with the platform's own handler and has a button that deletes it once confirmed, except the system files, which cannot be opened or deleted.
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
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.DEVICE_FILE) },
        snackbarHost = {
            state.message?.let {
                Snackbar(message = getTranslation(key = it), onDismiss = { store.send(action = DeviceFilesScreenAction.DismissMessage) })
            }
        }
    ) {
        DeviceFileList(
            items = state.files,
            onClick = { store.send(action = DeviceFilesScreenAction.OpenFile(path = it.path)) },
            onDelete = { store.send(action = DeviceFilesScreenAction.ChangeDeleting(file = it)) }
        )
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
            "navigation_device_file" to "Device Files"
        )
    )
    DeviceFilesScreen(
        sessionStore = previewStore(initialState = SessionState()),
        store = previewStore(initialState = DeviceFilesScreenState())
    )
}
