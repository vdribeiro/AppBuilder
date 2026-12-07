package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.toImmutableList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.AppInfo
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.hardware.Hardware
import com.app.builder.ui.LocalNfcController
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.container.UserProfile
import com.app.builder.ui.component.container.UserProfileHardware
import com.app.builder.ui.component.overlay.LanguageDialog
import com.app.builder.ui.core.overlay.Dialog
import com.app.builder.ui.devicelocation.LocalDeviceLocationProvider
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.open
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The User Profile Screen.
 *
 * @param store Provides the user profile state and receives its actions
 */
@Composable
fun UserProfileScreen(
    store: Store<UserProfileScreenState, UserProfileScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()
    val router = LocalRouter.current
    val uri = LocalUriHandler.current
    val deviceLocationProvider = LocalDeviceLocationProvider.current
    var appVersionClicks by remember { mutableIntStateOf(value = 0) }
    val nfc = LocalNfcController.current

    val hardware = buildList {
        if (flags.locationCapture && !state.guest) add(
            element = UserProfileHardware(
                name = "hardware_location",
                available = deviceLocationProvider.available,
                enabled = Hardware.LOCATION !in state.disabledHardware,
            )
        )
        if (flags.nfc) add(
            element = UserProfileHardware(
                name = "hardware_nfc",
                available = nfc.available,
                enabled = Hardware.NFC !in state.disabledHardware,
            )
        )
    }.toImmutableList()

    Screen(
        onBackClick = { router.back() },
        topBar = {
            TopActionBar(
                onBackClick = if (router.backStack.size > 1) {
                    { router.back() }
                } else null
            )
        },
    ) {
        UserProfile(
            guest = state.guest,
            name = state.name,
            image = state.image,
            language = state.language,
            onLanguageClick = if (state.languages.isNotEmpty()) {
                { store.send(action = UserProfileScreenAction.OpenLanguageDialog) }
            } else null,
            appVersion = state.appVersion,
            onAppVersionClick = {
                appVersionClicks++
                if (appVersionClicks >= EASTER_CLICKS) {
                    appVersionClicks = 0
                    router.navigate(screen = Screen.EasterEgg)
                }
            },
            onEditProfileClick = { router.navigate(screen = Screen.EditProfile) },
            onChangePasswordClick = { router.navigate(screen = Screen.ChangePassword) },
            hardware = hardware,
            onHardwareChange = { name, enabled ->
                val hardware = when (name) {
                    "hardware_nfc" -> Hardware.NFC
                    "hardware_location" -> Hardware.LOCATION
                    else -> null
                }
                hardware?.let { store.send(action = UserProfileScreenAction.SetHardwareEnabled(hardware = it, enabled = enabled)) }
            },
            onNotificationsClick = if (flags.notifications) {
                { store.send(action = UserProfileScreenAction.Notifications) }
            } else null,
            onLogoutClick = { store.send(action = UserProfileScreenAction.OpenLogoutDialog) },
            onResetClick = { store.send(action = UserProfileScreenAction.OpenResetDialog) },
            onHelpClick = if (flags.help && !state.guest) {
                { router.navigate(screen = Screen.Help) }
            } else null,
            onSendFeedbackClick = { router.navigate(screen = Screen.Error(error = false)) },
            onCopyrightClick = { uri.open(uri = AppInfo.COPYRIGHT) },
            onPrivacyPolicyClick = { uri.open(uri = AppInfo.PRIVACY_POLICY) },
        )
    }

    if (state.languageDialogOpen) LanguageDialog(
        languages = state.languages,
        selectedLanguage = state.pickedLanguage,
        onLanguageSelected = { store.send(action = UserProfileScreenAction.PickLanguage(languageIso = it)) },
        onApply = { store.send(action = UserProfileScreenAction.ApplyLanguage) },
        onDismiss = { store.send(action = UserProfileScreenAction.DismissLanguageDialog) },
    )

    if (state.logoutDialogOpen) Dialog(
        modifier = Modifier.testTag(tag = "logout_dialog"),
        title = getTranslation(key = "logout_dialog_title"),
        text = getTranslation(key = "logout_dialog_text"),
        confirmText = getTranslation(key = "logout_dialog_confirm"),
        dismissText = getTranslation(key = "logout_dialog_cancel"),
        onConfirm = { store.send(action = UserProfileScreenAction.Logout) },
        onDismiss = { store.send(action = UserProfileScreenAction.DismissLogoutDialog) },
    )

    if (state.resetDialogOpen) Dialog(
        modifier = Modifier.testTag(tag = "reset_dialog"),
        title = getTranslation(key = "reset_dialog_title"),
        text = getTranslation(key = "reset_dialog_text"),
        confirmText = getTranslation(key = "reset_dialog_confirm"),
        dismissText = getTranslation(key = "reset_dialog_cancel"),
        onConfirm = { store.send(action = UserProfileScreenAction.Reset) },
        onDismiss = { store.send(action = UserProfileScreenAction.DismissResetDialog) },
    )
}

/** Number of clicks to open Easter eggs. */
private const val EASTER_CLICKS = 5

@PreviewLightDark
@Composable
private fun UserProfileScreenPreview() = Preview {
    UserProfileScreen(
        store = previewStore(initialState = UserProfileScreenState()),
    )
}
