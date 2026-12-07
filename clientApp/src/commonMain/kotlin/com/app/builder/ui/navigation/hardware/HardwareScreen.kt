package com.app.builder.ui.navigation.hardware

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.devicelocation.DeviceLocationProvider
import com.app.builder.core.media.AudioPlayer
import com.app.builder.core.media.Camera
import com.app.builder.core.nfc.NfcController
import com.app.builder.ui.LocalAudioPlayer
import com.app.builder.ui.LocalCamera
import com.app.builder.ui.LocalNfcController
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.list.ListItem
import com.app.builder.ui.devicelocation.LocalDeviceLocationProvider
import com.app.builder.ui.getTranslation
import com.app.builder.ui.lifecycle.Register
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.permission.LocalPermissionManager
import com.app.builder.ui.permission.Permission
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Hardware Screen, listing the hardware controllers: NFC, camera, audio player and device location.
 * Each one shows whether it is available on this device, its current state and whether the app holds the permission it needs.
 * The permissions are read when the screen opens and each time the application enters the foreground.
 *
 * @param sessionStore The session store shared by every screen.
 */
@Composable
fun HardwareScreen(
    sessionStore: Store<SessionState, Unit>,
) {
    val router = LocalRouter.current
    val nfc = LocalNfcController.current
    val camera = LocalCamera.current
    val audioPlayer = LocalAudioPlayer.current
    val deviceLocationProvider = LocalDeviceLocationProvider.current
    val permissionManager = LocalPermissionManager.current

    val nfcState by nfc.state.collectAsStateWithLifecycle()
    val cameraState by camera.state.collectAsStateWithLifecycle()
    val audioPlayerState by audioPlayer.state.collectAsStateWithLifecycle()
    val deviceLocationState by deviceLocationProvider.state.collectAsStateWithLifecycle()

    var foregroundCount by remember { mutableIntStateOf(value = 0) }
    Register(onForeground = { foregroundCount++ })
    val cameraPermitted by produceState<Boolean?>(initialValue = null, key1 = permissionManager, key2 = foregroundCount) {
        value = permissionManager.hasPermission(permission = Permission.CAMERA)
    }
    val locationPermitted by produceState<Boolean?>(initialValue = null, key1 = permissionManager, key2 = foregroundCount) {
        value = permissionManager.hasPermission(permission = Permission.LOCATION)
    }

    Screen(
        onBackClick = { router.navigate(screen = Screen.Home, option = Router.NavOption.CLEAR) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.HARDWARE) },
    ) {
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            item {
                Card {
                    HardwareItem(
                        name = "hardware_location",
                        icon = Icons.Default.GpsFixed,
                        available = deviceLocationProvider.available,
                        state = when (deviceLocationState) {
                            DeviceLocationProvider.State.Idle -> "hardware_state_idle"
                            DeviceLocationProvider.State.Active -> "hardware_state_active"
                        },
                        permission = locationPermitted.permissionKey,
                    )
                    Divider()
                    HardwareItem(
                        name = "hardware_nfc",
                        icon = Icons.Default.Nfc,
                        available = nfc.available,
                        state = when (nfcState) {
                            NfcController.State.Idle -> "hardware_state_idle"
                            NfcController.State.Scanning -> "hardware_state_scanning"
                            NfcController.State.Writing -> "hardware_state_writing"
                        },
                        permission = "hardware_permission_not_required",
                    )
                    Divider()
                    HardwareItem(
                        name = "hardware_camera",
                        icon = Icons.Default.Camera,
                        available = camera.available,
                        state = when (cameraState) {
                            Camera.State.Idle -> "hardware_state_idle"
                            Camera.State.Previewing -> "hardware_state_previewing"
                            Camera.State.Recording -> "hardware_state_recording"
                        },
                        permission = cameraPermitted.permissionKey,
                    )
                    Divider()
                    HardwareItem(
                        name = "hardware_audio",
                        icon = Icons.Default.MusicNote,
                        available = audioPlayer.available,
                        state = when (audioPlayerState) {
                            AudioPlayer.State.Idle -> "hardware_state_idle"
                            AudioPlayer.State.Playing -> "hardware_state_playing"
                            AudioPlayer.State.Paused -> "hardware_state_paused"
                        },
                        permission = "hardware_permission_not_required",
                    )
                    Divider()
                }
            }
        }
    }
}

/**
 * A list item describing a hardware controller: its availability, its state and its permission, one per line.
 *
 * @param name The translation key of the controller's name, also the test tag of the item.
 * @param icon The icon of the controller.
 * @param available Whether the controller is available on this device.
 * @param state The translation key of the controller's current state.
 * @param permission The translation key of the controller's permission status.
 */
@Composable
private fun HardwareItem(
    name: String,
    icon: ImageVector,
    available: Boolean,
    state: String,
    permission: String,
) {
    ListItem(
        modifier = Modifier.testTag(tag = name),
        headlineText = getTranslation(key = name),
        supportingText = listOf(
            "hardware_availability" to if (available) "hardware_available" else "hardware_unavailable",
            "hardware_state" to state,
            "hardware_permission" to permission,
        ).map { (label, value) -> "${getTranslation(key = label)}: ${getTranslation(key = value)}" }.joinToString(separator = "\n"),
        leadingContent = { Icon(imageVector = icon) },
    )
}

/** The translation key of the permission status: granted for `true`, not granted for `false`, being checked for `null`. */
private val Boolean?.permissionKey: String
    get() = when (this) {
        true -> "hardware_permission_granted"
        false -> "hardware_permission_not_granted"
        null -> "hardware_permission_checking"
    }

@PreviewLightDark
@Composable
private fun HardwareScreenPreview() = Preview {
    HardwareScreen(
        sessionStore = previewStore(initialState = SessionState()),
    )
}
