package com.app.builder.ui.navigation.hardware

import kotlin.test.Test
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.media.Camera
import com.app.builder.core.nfc.NfcController
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.LocalCamera
import com.app.builder.ui.LocalNfcController
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.permission.LocalPermissionManager
import com.app.builder.ui.permission.Permission
import com.app.builder.ui.permission.PermissionManager

/** Reports itself as available, without reaching any platform NFC API. */
private class FakeNfcController: NfcController() {
    override val available: Boolean = true
}

/** Reports itself as available, without reaching any platform camera API. */
private class FakeCamera: Camera() {
    override val available: Boolean = true
}

/** Holds the camera permission and no other. */
private class CameraPermissionManager: PermissionManager() {
    override suspend fun hasPermission(permission: Permission): Boolean = permission == Permission.CAMERA
}

class HardwareScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies that the hardware screen renders its bars and lists every controller as unavailable and idle when the device has none of them. */
    @Test
    fun listsEveryControllerAsUnavailable() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }

        setUI { HardwareScreen(sessionStore = sessionStore) }
        waitForIdle()

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        listOf("hardware_nfc", "hardware_camera", "hardware_audio", "hardware_location").forEach { tag ->
            onNodeWithTag(testTag = tag).assertIsDisplayed()
        }
        onAllNodesWithText(text = "hardware_availability: hardware_unavailable", substring = true).assertCountEquals(expectedSize = 4)
        onAllNodesWithText(text = "hardware_state: hardware_state_idle", substring = true).assertCountEquals(expectedSize = 4)
        onAllNodesWithText(text = "hardware_permission: hardware_permission_not_required", substring = true).assertCountEquals(expectedSize = 2)
        onAllNodesWithText(text = "hardware_permission: hardware_permission_not_granted", substring = true).assertCountEquals(expectedSize = 2)
    }

    /** Verifies that an available controller shows as available, and that a held permission shows as granted. */
    @Test
    fun showsAvailabilityAndPermission() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }

        setUI {
            CompositionLocalProvider(
                LocalNfcController provides FakeNfcController(),
                LocalCamera provides FakeCamera(),
                LocalPermissionManager provides CameraPermissionManager(),
            ) {
                HardwareScreen(sessionStore = sessionStore)
            }
        }
        waitForIdle()

        onNodeWithText(text = "hardware_availability: hardware_available\nhardware_state: hardware_state_idle\nhardware_permission: hardware_permission_not_required").assertIsDisplayed()
        onNodeWithText(text = "hardware_availability: hardware_available\nhardware_state: hardware_state_idle\nhardware_permission: hardware_permission_granted").assertIsDisplayed()
        onAllNodesWithText(text = "hardware_availability: hardware_unavailable", substring = true).assertCountEquals(expectedSize = 2)
        onNodeWithText(text = "hardware_permission: hardware_permission_not_granted", substring = true).assertIsDisplayed()
    }
}
