package com.app.builder.ui.navigation.camera

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.media.Camera
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.LocalCamera
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.permission.LocalPermissionManager
import com.app.builder.ui.permission.Permission
import com.app.builder.ui.permission.PermissionManager

/** Reports itself as available and permitted, answering captures with fixed paths, without reaching any platform camera API. */
private class FakeCamera: Camera() {
    override val available: Boolean = true

    /** The callback of the recording in progress, if any. */
    private var onRecordingResult: ((String) -> Unit)? = null

    override fun hasPermission(): Boolean = true

    override fun platformCapturePhoto(onResult: (String?) -> Unit) = onResult("photo.jpg")

    override fun platformStartRecording(onResult: (String) -> Unit) {
        onRecordingResult = onResult
    }

    override fun platformStopRecording() {
        onRecordingResult?.invoke("video.mp4")
        onRecordingResult = null
    }
}

/** Grants every permission without reaching any platform permission API. */
private class GrantingPermissionManager: PermissionManager() {
    override suspend fun hasPermission(permission: Permission): Boolean = true
}

class CameraScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, camera = true) }
    }

    /**
     * Shows the camera screen for a logged in user.
     *
     * @param camera The camera the screen uses.
     * @param permissionManager The permission manager the screen uses.
     */
    private suspend fun ComposeUiTest.setCameraScreen(camera: Camera, permissionManager: PermissionManager) {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }

        setUI {
            CompositionLocalProvider(
                LocalCamera provides camera,
                LocalPermissionManager provides permissionManager,
            ) {
                CameraScreen(sessionStore = sessionStore)
            }
        }
    }

    /** Verifies that the camera screen renders its bars and that its controls follow the camera's state. */
    @Test
    fun cameraScreen() = runUITest {
        val camera = FakeCamera()
        setCameraScreen(camera = camera, permissionManager = GrantingPermissionManager())

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()

        // Idle: only Start is offered.
        onNodeWithContentDescription(label = "camera_start").assertIsEnabled()
        onNodeWithContentDescription(label = "camera_front").assertIsNotEnabled()
        onNodeWithContentDescription(label = "camera_photo").assertIsNotEnabled()
        onNodeWithContentDescription(label = "camera_record").assertIsNotEnabled()

        // Previewing: the preview can be stopped, flipped, photographed or recorded.
        onNodeWithContentDescription(label = "camera_start").performClick()
        waitUntil { camera.state.value == Camera.State.Previewing }

        onNodeWithContentDescription(label = "camera_stop").assertIsEnabled()
        onNodeWithContentDescription(label = "camera_photo").assertIsEnabled()
        onNodeWithContentDescription(label = "camera_record").assertIsEnabled()
        onNodeWithText(text = "camera_recording").assertDoesNotExist()

        // Toggling the lens relabels the button with the other lens.
        onNodeWithContentDescription(label = "camera_front").performClick()
        waitUntil { camera.facing.value == Camera.Facing.FRONT }
        onNodeWithContentDescription(label = "camera_back").assertIsEnabled()

        // A captured photo is reported in the snackbar.
        onNodeWithContentDescription(label = "camera_photo").performClick()
        onNodeWithText(text = "camera_photo_saved").assertIsDisplayed()

        // The snackbar overlaps the controls from here on, so they are clicked through their semantics instead of a pointer tap.
        // Recording: the record button finishes the recording and the recording marker shows.
        onNodeWithContentDescription(label = "camera_record").performSemanticsAction(key = SemanticsActions.OnClick)
        waitUntil { camera.state.value == Camera.State.Recording }

        onNodeWithText(text = "camera_recording").assertIsDisplayed()
        onNodeWithContentDescription(label = "camera_photo").assertIsNotEnabled()
        onNodeWithContentDescription(label = "camera_back").assertIsNotEnabled()
        onNodeWithContentDescription(label = "camera_finish").assertIsEnabled()

        // Finishing the recording reports the video and returns to the preview.
        onNodeWithContentDescription(label = "camera_finish").performSemanticsAction(key = SemanticsActions.OnClick)
        waitUntil { camera.state.value == Camera.State.Previewing }
        onNodeWithText(text = "camera_video_saved").assertIsDisplayed()
        onNodeWithContentDescription(label = "camera_record").assertIsEnabled()

        // Stopped: back to the idle controls.
        onNodeWithContentDescription(label = "camera_stop").performSemanticsAction(key = SemanticsActions.OnClick)
        waitUntil { camera.state.value == Camera.State.Idle }

        onNodeWithContentDescription(label = "camera_start").assertIsEnabled()
        onNodeWithContentDescription(label = "camera_record").assertIsNotEnabled()
    }

    /** Verifies that a camera that is not available shows only the not supported label. */
    @Test
    fun cameraScreenNotSupported() = runUITest {
        setCameraScreen(camera = Camera(), permissionManager = GrantingPermissionManager())

        onNodeWithText(text = "camera_not_supported").assertIsDisplayed()
        onNodeWithContentDescription(label = "camera_start").assertDoesNotExist()
    }

    /** Verifies that a refused camera permission shows the permission denied label and leaves the camera idle. */
    @Test
    fun cameraScreenPermissionDenied() = runUITest {
        val camera = FakeCamera()
        setCameraScreen(camera = camera, permissionManager = PermissionManager())

        onNodeWithText(text = "camera_permission_denied").assertDoesNotExist()

        onNodeWithContentDescription(label = "camera_start").performClick()
        waitUntil { onAllNodesWithText(text = "camera_permission_denied").fetchSemanticsNodes().isNotEmpty() }

        onNodeWithContentDescription(label = "camera_start").assertIsEnabled()
        assertEquals(expected = Camera.State.Idle, actual = camera.state.value)
    }
}
