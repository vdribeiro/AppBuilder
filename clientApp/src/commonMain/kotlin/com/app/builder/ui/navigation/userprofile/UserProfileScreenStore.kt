package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.Application
import com.app.builder.core.devicelocation.DeviceLocationProvider
import com.app.builder.core.locale.Language
import com.app.builder.core.locale.observeLanguage
import com.app.builder.core.nfc.NfcController
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.resource.ImageResource
import com.app.builder.data.storage.AppFile
import com.app.builder.data.theme.CustomTheme
import com.app.builder.data.theme.ThemeCache
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.translation.TranslationUseCases
import com.app.builder.ui.component.image.toImage
import com.app.builder.ui.core.image.Image
import com.app.builder.ui.store.Store

/**
 * Store backing the user profile screen.
 *
 * @param state The initial [UserProfileScreenState].
 * @property authenticationUseCases Use cases used to observe and log out the current user.
 * @property translationUseCases Use cases used to observe the languages holding translations and to select the app language.
 */
class UserProfileScreenStore(
    state: UserProfileScreenState,
    private val authenticationUseCases: AuthenticationUseCases,
    private val translationUseCases: TranslationUseCases,
): Store<UserProfileScreenState, UserProfileScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: UserProfileScreenState, action: UserProfileScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is UserProfileScreenAction.SetNfcEnabled -> setNfcEnabled(action = action)
            is UserProfileScreenAction.SetLocationEnabled -> setLocationEnabled(action = action)
            UserProfileScreenAction.OpenLogoutDialog -> updateState { it.copy(logoutDialogOpen = true) }
            UserProfileScreenAction.Logout -> logout()
            UserProfileScreenAction.DismissLogoutDialog -> updateState { it.copy(logoutDialogOpen = false) }
            UserProfileScreenAction.OpenResetDialog -> updateState { it.copy(resetDialogOpen = true) }
            UserProfileScreenAction.Reset -> reset()
            UserProfileScreenAction.DismissResetDialog -> updateState { it.copy(resetDialogOpen = false) }
            UserProfileScreenAction.OpenLanguageDialog -> updateState { it.copy(languageDialogOpen = true, pickedLanguage = state.selectedLanguage) }
            is UserProfileScreenAction.PickLanguage -> updateState { it.copy(pickedLanguage = action.languageIso) }
            UserProfileScreenAction.ApplyLanguage -> applyLanguage(state = state)
            UserProfileScreenAction.DismissLanguageDialog -> updateState { it.copy(languageDialogOpen = false) }
            UserProfileScreenAction.OpenThemeDialog -> updateState { it.copy(themeDialogOpen = true, pickedThemeMode = state.themeMode) }
            is UserProfileScreenAction.PickTheme -> updateState { it.copy(pickedThemeMode = action.themeMode) }
            UserProfileScreenAction.ApplyTheme -> applyTheme(state = state)
            UserProfileScreenAction.DismissThemeDialog -> updateState { it.copy(themeDialogOpen = false) }
        }
    }

    /**
     * Observes the current user, and whether its account can log in with its password and has a tag.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        authenticationUseCases.observeCurrentUser().observe(id = "current_user") { user ->
            val userImage = when (user) {
                null -> ImageResource.Kotlin.toImage()
                else -> user.avatar?.let { avatar -> Image(url = avatar) }
            }
            updateState {
                it.copy(
                    guest = user == null,
                    userUuid = user?.uuid?.toString(),
                    name = user?.name,
                    image = userImage
                )
            }
        }

        authenticationUseCases.observeCurrentAccount().observe(id = "current_account") { account ->
            updateState { it.copy(passwordAllowed = account == null || LoginMethod.PASSWORD in account.loginMethods, tagSet = account?.tagCreatedAt != null) }
        }

        observeLanguage().observe(id = "language") { language ->
            updateState { it.copy(language = language) }
        }

        ThemeCache.flow.observe(id = "theme") { theme ->
            updateState { it.copy(themeMode = theme.mode) }
        }

        Language.flow.observe(id = "selected_language") { selectedLanguage ->
            updateState { it.copy(selectedLanguage = selectedLanguage) }
        }

        translationUseCases.observeLanguages().observe(id = "languages") { languages ->
            updateState { it.copy(languages = languages.toPersistentList()) }
        }

        NfcController.Switch.flow.observe(id = "nfc_enabled") { enabled ->
            updateState { it.copy(nfcEnabled = enabled) }
        }

        DeviceLocationProvider.Switch.flow.observe(id = "location_enabled") { enabled ->
            updateState { it.copy(locationEnabled = enabled) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Closes the logout dialog and logs out the current user.
     *
     * @return The [Job] representing this execution.
     */
    private fun logout(): Job = launch(id = "logout") {
        Telemetry.info(tag = TAG, message = "Logout")

        updateState { it.copy(logoutDialogOpen = false) }
        authenticationUseCases.observeCurrentUser().firstOrNull()?.let {
            authenticationUseCases.logout(userUuid = it.uuid)
        }
    }

    /**
     * Closes the language dialog and selects the language picked in it as the language the app is shown in.
     *
     * @param state State holding the picked language.
     * @return The [Job] representing this execution.
     */
    private fun applyLanguage(state: UserProfileScreenState): Job = launch(id = "applyLanguage") {
        Telemetry.info(tag = TAG, message = "Apply language ${state.pickedLanguage}")

        updateState { it.copy(languageDialogOpen = false) }
        translationUseCases.selectLanguage(languageIso = state.pickedLanguage)
    }

    /**
     * Closes the theme dialog, applies the theme mode picked in it and saves the theme, deleting the file when it holds no customizations.
     *
     * @param state State holding the picked theme mode.
     * @return The [Job] representing this execution.
     */
    private fun applyTheme(state: UserProfileScreenState): Job = launch(id = "applyTheme") {
        Telemetry.info(tag = TAG, message = "Apply theme ${state.pickedThemeMode}")

        updateState { it.copy(themeDialogOpen = false) }
        val theme = ThemeCache.setMode(mode = state.pickedThemeMode)
        if (!AppFile.theme.save { theme.takeUnless { it == CustomTheme() } }) Telemetry.error(tag = TAG, message = "Unable to save the theme")
    }

    /**
     * Switches NFC on or off for the current user on this device and saves the choice.
     *
     * @param action Action holding the new value.
     * @return The [Job] representing this execution.
     */
    private fun setNfcEnabled(action: UserProfileScreenAction.SetNfcEnabled): Job = launch(id = "setNfcEnabled") {
        Telemetry.info(tag = TAG, message = "Set NFC enabled as ${action.enabled}")

        if (!AppFile.devicePreferences.setNfc(enabled = action.enabled)) {
            return@launch Telemetry.error(tag = TAG, message = "Unable to save NFC enabled as ${action.enabled}")
        }
        NfcController.Switch.set { action.enabled }
    }

    /**
     * Switches the device location on or off for the current user on this device and saves the choice.
     *
     * @param action Action holding the new value.
     * @return The [Job] representing this execution.
     */
    private fun setLocationEnabled(action: UserProfileScreenAction.SetLocationEnabled): Job = launch(id = "setLocationEnabled") {
        Telemetry.info(tag = TAG, message = "Set location enabled as ${action.enabled}")

        if (!AppFile.devicePreferences.setLocation(enabled = action.enabled)) {
            return@launch Telemetry.error(tag = TAG, message = "Unable to save location enabled as ${action.enabled}")
        }
        DeviceLocationProvider.Switch.set { action.enabled }
    }

    /**
     * Closes the reset dialog and resets the app's local data.
     *
     * @return The [Job] representing this execution.
     */
    private fun reset(): Job = launch(id = "reset") {
        Telemetry.info(tag = TAG, message = "Reset")

        updateState { it.copy(resetDialogOpen = false) }
        Application.reset()
    }

    companion object {
        private const val TAG = "UserProfileStore"
    }
}