package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.toImmutableList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.app.builder.ui.core.overlay.Dialog
import com.app.builder.ui.devicelocation.LocalDeviceLocationProvider
import com.app.builder.ui.feature.user.LanguageDialog
import com.app.builder.ui.feature.user.ThemeDialog
import com.app.builder.ui.feature.user.UserProfile
import com.app.builder.ui.feature.user.UserProfileHardware
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore
import com.app.builder.ui.uri.open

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
    val nfc = LocalNfcController.current

    val hardware = buildList {
        if (flags.locationCapture && !state.guest) add(
            element = UserProfileHardware(
                name = Hardware.LOCATION.translationKey,
                available = deviceLocationProvider.available,
                enabled = Hardware.LOCATION !in state.disabledHardware,
            )
        )
        if (flags.nfc) add(
            element = UserProfileHardware(
                name = Hardware.NFC.translationKey,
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
            themeMode = state.themeMode,
            onThemeClick = { store.send(action = UserProfileScreenAction.OpenThemeDialog) },
            appVersion = state.appVersion,
            onAppVersionClick = if (flags.easterEggs) {
                { router.navigate(screen = Screen.EasterEgg) }
            } else null,
            onUserClick = state.userUuid?.let { uuid -> { router.navigate(screen = Screen.UserDetail(uuid = uuid)) } },
            onAccountClick = state.userUuid?.let { uuid -> { router.navigate(screen = Screen.Account(uuid = uuid)) } },
            onChangePasswordClick = if (state.passwordAllowed) {
                { router.navigate(screen = Screen.ChangePassword) }
            } else null,
            onChangePinClick = if (flags.nfc && !state.guest && state.tagSet) {
                { router.navigate(screen = Screen.ChangePin) }
            } else null,
            hardware = hardware,
            onHardwareChange = { name, enabled ->
                val hardware = Hardware.entries.firstOrNull { it.translationKey == name }
                hardware?.let { store.send(action = UserProfileScreenAction.SetHardwareEnabled(hardware = it, enabled = enabled)) }
            },
            onNavigationOrderClick = if (!state.guest) {
                { router.navigate(screen = Screen.NavigationOrder) }
            } else null,
            onNotificationsClick = if (flags.notifications && !state.guest) {
                { router.navigate(screen = Screen.NotificationPreferences) }
            } else null,
            onJobsClick = if (flags.jobs && !state.guest) {
                { router.navigate(screen = Screen.Jobs) }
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

    if (state.themeDialogOpen) ThemeDialog(
        selectedMode = state.pickedThemeMode,
        onModeSelected = { store.send(action = UserProfileScreenAction.PickTheme(themeMode = it)) },
        onApply = { store.send(action = UserProfileScreenAction.ApplyTheme) },
        onDismiss = { store.send(action = UserProfileScreenAction.DismissThemeDialog) },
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

/** The translation key of the hardware's label. */
private val Hardware.translationKey: String
    get() = when (this) {
        Hardware.LOCATION -> "hardware_location"
        Hardware.NFC -> "hardware_nfc"
    }

@PreviewLightDark
@Composable
private fun UserProfileScreenPreview() = Preview {
    UserProfileScreen(
        store = previewStore(initialState = UserProfileScreenState()),
    )
}
