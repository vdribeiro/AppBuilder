package com.app.builder.ui.navigation.camera

import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.media.Camera
import com.app.builder.ui.LocalCamera
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.overlay.Badge
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation
import com.app.builder.ui.media.CameraPreview
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.permission.LocalPermissionManager
import com.app.builder.ui.permission.Permission
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Camera Screen.
 *
 * @param sessionStore The session store shared by every screen.
 */
@Composable
fun CameraScreen(
    sessionStore: Store<SessionState, Unit>,
) {
    val router = LocalRouter.current
    val permissionManager = LocalPermissionManager.current
    val camera = LocalCamera.current
    val coroutineScope = rememberCoroutineScope()

    val state by camera.state.collectAsStateWithLifecycle()
    val facing by camera.facing.collectAsStateWithLifecycle()

    var snackbarMessage by remember { mutableStateOf<String?>(value = null) }
    var permissionDenied by remember { mutableStateOf(value = false) }

    Screen(
        onBackClick = { router.navigate(screen = Screen.Home, option = Router.NavOption.CLEAR) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.CAMERA) },
        snackbarHost = {
            snackbarMessage?.let {
                Snackbar(message = getTranslation(key = it), onDismiss = { snackbarMessage = null })
            }
        }
    ) {
        if (!camera.available) {
            Text(modifier = Modifier.align(alignment = Alignment.Center), text = getTranslation(key = "camera_not_supported"))
            return@Screen
        }

        if (permissionDenied) {
            Text(modifier = Modifier.align(alignment = Alignment.Center), text = getTranslation(key = "camera_permission_denied"))
        } else {
            CameraPreview(modifier = Modifier.fillMaxSize(), camera = camera)
        }

        if (state == Camera.State.Recording) {
            Badge(modifier = Modifier.align(alignment = Alignment.TopCenter), text = getTranslation(key = "camera_recording"))
        }

        Row(
            modifier = Modifier
                .align(alignment = Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(space = 8.dp)
        ) {
            Button(
                modifier = Modifier.weight(weight = 1f),
                style = ButtonStyle.FILLED,
                text = getTranslation(key = if (state == Camera.State.Idle) "camera_start" else "camera_stop"),
            ) {
                if (state != Camera.State.Idle) return@Button camera.stopPreview()
                coroutineScope.launch {
                    permissionDenied = !permissionManager.grantPermission(permission = Permission.CAMERA)
                    if (!permissionDenied) camera.startPreview()
                }
            }
            Button(
                modifier = Modifier.weight(weight = 1f),
                style = ButtonStyle.FILLED,
                text = getTranslation(key = if (facing == Camera.Facing.BACK) "camera_front" else "camera_back"),
                enabled = state == Camera.State.Previewing,
            ) {
                camera.toggleFacing()
            }
            Button(
                modifier = Modifier.weight(weight = 1f),
                style = ButtonStyle.FILLED,
                text = getTranslation(key = "camera_photo"),
                enabled = state == Camera.State.Previewing,
            ) {
                camera.capturePhoto { path -> snackbarMessage = if (path == null) "camera_photo_failed" else "camera_photo_saved" }
            }
            Button(
                modifier = Modifier.weight(weight = 1f),
                style = ButtonStyle.FILLED,
                text = getTranslation(key = if (state == Camera.State.Recording) "camera_finish" else "camera_record"),
                enabled = state != Camera.State.Idle,
            ) {
                if (state == Camera.State.Recording) camera.stopRecording() else camera.startRecording { snackbarMessage = "camera_video_saved" }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun CameraScreenPreview() = Preview {
    CameraScreen(
        sessionStore = previewStore(initialState = SessionState()),
    )
}
