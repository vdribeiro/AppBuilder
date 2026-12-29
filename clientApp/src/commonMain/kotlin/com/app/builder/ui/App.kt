package com.app.builder.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.Application
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.devicelocation.DeviceLocationProvider
import com.app.builder.core.media.Camera
import com.app.builder.core.media.MusicPlayer
import com.app.builder.core.media.SoundEffects
import com.app.builder.core.nfc.NfcController
import com.app.builder.data.http.RequiredUpdate
import com.app.builder.ui.devicelocation.LocalDeviceLocationProvider
import com.app.builder.ui.media.rememberCamera
import com.app.builder.ui.media.rememberMusicPlayer
import com.app.builder.ui.media.rememberSoundEffects
import com.app.builder.ui.navigation.AuthenticatedNavigation
import com.app.builder.ui.navigation.DeepLinks
import com.app.builder.ui.navigation.LoadingNavigation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Navigation
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.UnauthenticatedNavigation
import com.app.builder.ui.navigation.appinuse.AppInUseScreen
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.navigation.loadingScreen
import com.app.builder.ui.navigation.rememberRouter
import com.app.builder.ui.navigation.unauthenticatedScreen
import com.app.builder.ui.navigation.updaterequired.UpdateRequiredScreen
import com.app.builder.ui.nfc.rememberNfcController
import com.app.builder.ui.permission.LocalPermissionManager
import com.app.builder.ui.permission.Permission
import com.app.builder.ui.permission.PermissionManager
import com.app.builder.ui.permission.rememberPermissionManager

/** CompositionLocal providing the current [Application.State]. */
val LocalApplicationState: ProvidableCompositionLocal<Application.State> = staticCompositionLocalOf { Application.State.LOADING }

/** CompositionLocal providing the current [MusicPlayer]. */
val LocalMusicPlayer: ProvidableCompositionLocal<MusicPlayer> = staticCompositionLocalOf { MusicPlayer() }

/** CompositionLocal providing the current [SoundEffects]. */
val LocalSoundEffects: ProvidableCompositionLocal<SoundEffects> = staticCompositionLocalOf { SoundEffects() }

/** CompositionLocal providing the current [Camera]. */
val LocalCamera: ProvidableCompositionLocal<Camera> = staticCompositionLocalOf { Camera() }

/** CompositionLocal providing the current [NfcController]. */
val LocalNfcController: ProvidableCompositionLocal<NfcController> = staticCompositionLocalOf { NfcController() }

/** CompositionLocal providing the action that reloads the app, or `null` when the platform has none. */
val LocalReloadApp: ProvidableCompositionLocal<(() -> Unit)?> = staticCompositionLocalOf { null }

/**
 * Root Composable for the application UI.
 * Applies the [AppTheme], injects CompositionLocals, and routes to [Navigation], to [AppInUseScreen] while the app is in use by another running instance, or to [UpdateRequiredScreen] while the server refuses this app version.
 *
 * @param modifier Modifier to be applied to the layout.
 * @param compositionValues Platform-specific [ProvidedValue]s injected into the Compose tree.
 */
@Composable
fun App(
    modifier: Modifier = Modifier,
    compositionValues: List<ProvidedValue<*>> = emptyList(),
) {
    val dependency by Application.dependency.collectAsState()
    val userDependency by Application.userDependency.collectAsState()
    val appState by Application.state.collectAsState()
    val account by Application.account.collectAsState()
    val requiredUpdate by RequiredUpdate.flow.collectAsState()

    val userUuid = userDependency?.userUuid
    val router: Router = when (appState) {
        Application.State.INACTIVE, Application.State.UPDATE_REQUIRED, Application.State.LOADING -> rememberRouter(initialStack = listOf(element = loadingScreen))
        Application.State.UNAUTHENTICATED -> rememberRouter(initialStack = listOf(element = unauthenticatedScreen))
        Application.State.AUTHENTICATED -> key(userUuid) { rememberRouter(initialStack = listOf(element = authenticatedScreen)) }
    }
    val permissionManager: PermissionManager = rememberPermissionManager()
    val musicPlayer: MusicPlayer = rememberMusicPlayer()
    val soundEffects: SoundEffects = rememberSoundEffects()
    val camera: Camera = rememberCamera()
    val nfcController: NfcController = rememberNfcController()
    val providedValues = remember(
        compositionValues,
        appState,
        router,
        permissionManager,
        musicPlayer,
        soundEffects,
        camera,
        nfcController
    ) {
        compositionValues + listOf(
            LocalApplicationState provides appState,
            LocalRouter provides router,
            LocalPermissionManager provides permissionManager,
            LocalMusicPlayer provides musicPlayer,
            LocalSoundEffects provides soundEffects,
            LocalCamera provides camera,
            LocalNfcController provides nfcController
        )
    }

    AppTheme(compositionValues = providedValues) {
        AppCore {
            Application.RegisterLifecycles()

            val flags by ClientFlags.flow.collectAsState()
            val locationEnabled by DeviceLocationProvider.enabledFlow.collectAsState(initial = DeviceLocationProvider.enabled)

            LaunchedEffect(key1 = flags.notifications) {
                permissionManager.grantPermission(permission = Permission.NOTIFICATIONS)
            }

            when (appState) {
                Application.State.INACTIVE -> AppInUseScreen(onClick = Application::takeOwnership)
                Application.State.UPDATE_REQUIRED -> UpdateRequiredScreen(link = requiredUpdate?.link)
                Application.State.LOADING -> LoadingNavigation(modifier = modifier)
                Application.State.UNAUTHENTICATED -> UnauthenticatedNavigation(modifier = modifier, useCases = dependency?.userGraph?.useCases)
                Application.State.AUTHENTICATED -> AuthenticatedNavigation(modifier = modifier, useCases = userDependency?.useCases, account = account).also {
                    val deviceLocationProvider = LocalDeviceLocationProvider.current
                    LaunchedEffect(key1 = locationEnabled) {
                        if (permissionManager.grantPermission(permission = Permission.LOCATION)) {
                            deviceLocationProvider.startUpdate()
                        }
                    }
                }
            }

            DeepLinks()
        }
    }
}

@PreviewLightDark
@Composable
private fun AppPreview() = Preview {
    App()
}
