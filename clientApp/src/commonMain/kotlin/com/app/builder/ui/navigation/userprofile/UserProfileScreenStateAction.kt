package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.AppInfo
import com.app.builder.core.locale.getDeviceLanguage
import com.app.builder.data.theme.ThemeMode
import com.app.builder.ui.core.image.Image

/** The set of user-triggered intents available within the user profile. */
sealed interface UserProfileScreenAction {
    /**
     * Switches NFC on or off for the current user on this device.
     *
     * @param enabled `true` to switch it on, `false` to switch it off.
     */
    data class SetNfcEnabled(val enabled: Boolean): UserProfileScreenAction
    /**
     * Switches the device location on or off for the current user on this device.
     *
     * @param enabled `true` to switch it on, `false` to switch it off.
     */
    data class SetLocationEnabled(val enabled: Boolean): UserProfileScreenAction
    /** Opens the dialog asking to confirm the logout. */
    object OpenLogoutDialog: UserProfileScreenAction
    /** Closes the logout dialog and logs out the current user. */
    object Logout: UserProfileScreenAction
    /** Closes the logout dialog without logging out. */
    object DismissLogoutDialog: UserProfileScreenAction
    /** Opens the dialog asking to confirm the reset. */
    object OpenResetDialog: UserProfileScreenAction
    /** Closes the reset dialog and resets the app's local data. */
    object Reset: UserProfileScreenAction
    /** Closes the reset dialog without resetting. */
    object DismissResetDialog: UserProfileScreenAction
    /** Opens the language dialog with the selected language picked. */
    object OpenLanguageDialog: UserProfileScreenAction
    /**
     * Picks a language in the language dialog.
     *
     * @param languageIso ISO code of the language, or `null` to follow the device language.
     */
    data class PickLanguage(val languageIso: String?): UserProfileScreenAction
    /** Selects the language picked in the language dialog as the language the app is shown in, and closes the dialog. */
    object ApplyLanguage: UserProfileScreenAction
    /** Closes the language dialog without selecting a language. */
    object DismissLanguageDialog: UserProfileScreenAction
    /** Opens the theme dialog with the current theme mode picked. */
    object OpenThemeDialog: UserProfileScreenAction
    /**
     * Picks a theme mode in the theme dialog.
     *
     * @param themeMode The theme mode.
     */
    data class PickTheme(val themeMode: ThemeMode): UserProfileScreenAction
    /** Applies the theme mode picked in the theme dialog and closes the dialog. */
    object ApplyTheme: UserProfileScreenAction
    /** Closes the theme dialog without applying a theme mode. */
    object DismissThemeDialog: UserProfileScreenAction
}

/**
 * State for the user profile screen, holding the current user's details alongside locale and app info.
 *
 * @property guest true if it is a guest account, false otherwise.
 * @property userUuid UUID of the current user, or `null` for a guest.
 * @property name Name of the current user.
 * @property passwordAllowed Whether the account of the current user can log in with its password.
 * @property tagSet Whether the account of the current user has a tag.
 * @property image Image of the current user's avatar.
 * @property language ISO code of the language the app is shown in.
 * @property languages ISO codes of the languages holding translations.
 * @property selectedLanguage ISO code of the language selected for the app, or `null` while the app follows the device language.
 * @property languageDialogOpen Whether the language dialog is open.
 * @property pickedLanguage ISO code of the language picked in the language dialog, or `null` for the device language.
 * @property themeMode The color scheme the app displays.
 * @property themeDialogOpen Whether the theme dialog is open.
 * @property pickedThemeMode The theme mode picked in the theme dialog.
 * @property logoutDialogOpen Whether the dialog asking to confirm the logout is open.
 * @property resetDialogOpen Whether the dialog asking to confirm the reset is open.
 * @property appVersion Current app version, followed by its number.
 * @property nfcEnabled Whether the current user left NFC on for this device.
 * @property locationEnabled Whether the current user left the device location on for this device.
 */
data class UserProfileScreenState(
    val guest: Boolean = true,
    val userUuid: String? = null,
    val name: String? = null,
    val passwordAllowed: Boolean = true,
    val tagSet: Boolean = false,
    val image: Image? = null,
    val language: String = getDeviceLanguage(),
    val languages: ImmutableList<String> = persistentListOf(),
    val selectedLanguage: String? = null,
    val languageDialogOpen: Boolean = false,
    val pickedLanguage: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themeDialogOpen: Boolean = false,
    val pickedThemeMode: ThemeMode = ThemeMode.SYSTEM,
    val logoutDialogOpen: Boolean = false,
    val resetDialogOpen: Boolean = false,
    val appVersion: String = "${AppInfo.VERSION} (${AppInfo.VERSION_NUMBER})",
    val nfcEnabled: Boolean = true,
    val locationEnabled: Boolean = true,
)
