package com.app.builder.ui.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.builder.core.media.Camera
import com.app.builder.test.TestCase
import com.app.builder.ui.lifecycle.OverridableLifecycleOwner

class CameraTest: TestCase() {

    /** Verifies that [rememberCamera] provides a non-null [Camera]. */
    @Test
    fun rememberCameraProvidesADefaultCamera() = runUITest {
        var camera: Camera? = null

        setUI { camera = rememberCamera() }

        assertNotNull(actual = camera)
    }

    /** Verifies that [rememberCamera] provides the shared [Camera.instance]. */
    @Test
    fun rememberCameraUsesTheSharedInstance() = runUITest {
        var camera: Camera? = null

        setUI { camera = rememberCamera() }

        assertSame(expected = Camera.instance, actual = camera)
    }

    /** Verifies that [CameraPreview] renders without failing when given a camera that is not the platform's own. */
    @Test
    fun cameraPreviewRendersForANonPlatformCamera() = runUITest {
        setUI { CameraPreview(camera = Camera()) }
    }

    /** Verifies that moving the app to the background and back leaves the camera of [rememberCamera] idle when it was not previewing. */
    @Test
    fun backgroundAndForegroundKeepAnIdleCameraIdle() = runUITest {
        val lifecycleOwner = OverridableLifecycleOwner()
        var camera: Camera? = null
        setUI {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { camera = rememberCamera() }
        }

        pauseAndResume(lifecycleOwner = lifecycleOwner)

        assertEquals(expected = Camera.State.Idle, actual = camera?.state?.value)
    }
}
