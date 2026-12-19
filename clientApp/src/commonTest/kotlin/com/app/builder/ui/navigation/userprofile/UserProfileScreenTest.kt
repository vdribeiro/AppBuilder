package com.app.builder.ui.navigation.userprofile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.devicelocation.DeviceLocationProvider
import com.app.builder.core.hardware.Hardware
import com.app.builder.core.locale.Language
import com.app.builder.core.locale.now
import com.app.builder.core.nfc.NfcController
import com.app.builder.data.storage.AppFile
import com.app.builder.data.theme.ThemeCache
import com.app.builder.data.theme.ThemeMode
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.gateway.authentication.toAccountSchema
import com.app.builder.domain.gateway.translation.toTranslationSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.LocalNfcController
import com.app.builder.ui.devicelocation.LocalDeviceLocationProvider
import com.app.builder.ui.navigation.Screen

/** Reports itself as available, without reaching any platform NFC API. */
private class FakeNfcController: NfcController() {
    override val available: Boolean = true
}

/** Reports itself as available, without reaching any platform location API. */
private class FakeDeviceLocationProvider: DeviceLocationProvider() {
    override val available: Boolean = true
}

class UserProfileScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, help = true) }
    }

    /** Verifies that a guest only gets the language row and the about section without help, and that sending feedback opens the feedback screen. */
    @Test
    fun guestProfile() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(guest = false), authenticationUseCases = authenticationUseCases, translationUseCases = dependency.get().userGraph.useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { store.state.guest }
        assertNull(actual = store.state.name)

        onNodeWithText(text = "profile_about").assertIsDisplayed()
        onNodeWithText(text = "profile_account").assertDoesNotExist()
        onNodeWithText(text = "profile_logout").assertDoesNotExist()
        onNodeWithText(text = "profile_device").assertIsDisplayed()
        onNodeWithText(text = "profile_language").assertIsDisplayed()
        onNodeWithText(text = "profile_reset").assertDoesNotExist()
        onNodeWithText(text = "profile_help").assertDoesNotExist()

        onNodeWithText(text = "profile_send_feedback").performScrollTo().performClick()
        assertEquals(expected = listOf(Screen.Error(error = false)), actual = router.backStack.toList())
    }

    /** Verifies that help is hidden for a logged in user while the help client flag is disabled. */
    @Test
    fun helpHiddenWhenDisabled() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = authenticationUseCases, translationUseCases = dependency.get().userGraph.useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        onNode(matcher = hasScrollToNodeAction()).performScrollToNode(matcher = hasText(text = "profile_help"))
        onNodeWithText(text = "profile_help").assertIsDisplayed()

        ClientFlags.set { it.copy(help = false) }
        waitForIdle()

        onNodeWithText(text = "profile_help").assertDoesNotExist()
        onNode(matcher = hasScrollToNodeAction()).performScrollToNode(matcher = hasText(text = "profile_send_feedback"))
        onNodeWithText(text = "profile_send_feedback").assertIsDisplayed()
    }

    /** Verifies that help opens the help screen for a logged in user. */
    @Test
    fun help() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = authenticationUseCases, translationUseCases = dependency.get().userGraph.useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        onNode(matcher = hasScrollToNodeAction()).performScrollToNode(matcher = hasText(text = "profile_help"))
        onNodeWithText(text = "profile_help").performClick()
        assertEquals(expected = listOf(Screen.Help), actual = router.backStack.toList())
    }

    /** Verifies that user details opens the user detail screen of the current user for a logged in user. */
    @Test
    fun userDetails() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = authenticationUseCases, translationUseCases = dependency.get().userGraph.useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        onNodeWithTag(testTag = "profile_user_details").performScrollTo().performClick()
        assertEquals(expected = listOf<Screen>(Screen.UserDetail(uuid = FakeData.adminUser.uuid.toString())), actual = router.backStack.toList())
    }

    /** Verifies that change password opens the change password screen for a logged in user. */
    @Test
    fun changePassword() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = authenticationUseCases, translationUseCases = dependency.get().userGraph.useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        onNodeWithText(text = "profile_change_password").performScrollTo().performClick()
        assertEquals(expected = listOf(Screen.ChangePassword), actual = router.backStack.toList())
    }

    /** Verifies that change password is hidden for a user whose account can't log in with a password. */
    @Test
    fun changePasswordHiddenWithoutThePasswordMethod() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = authenticationUseCases, translationUseCases = dependency.get().userGraph.useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        onNodeWithText(text = "profile_change_password").performScrollTo().assertIsDisplayed()

        dependency.get().database.accountQueries.upsertAccount(Account = FakeData.adminAccount.copy(loginMethods = setOf(LoginMethod.TAG), modifiedAt = now()).toAccountSchema())
        waitUntil { !store.state.passwordAllowed }
        onNodeWithText(text = "profile_change_password").assertDoesNotExist()
    }

    /** Verifies that PIN opens the change PIN screen for a logged in user whose account has a tag while the NFC flag is on, and is hidden without a tag or while the flag is off. */
    @Test
    fun changePin() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = authenticationUseCases, translationUseCases = dependency.get().userGraph.useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        onNodeWithText(text = "profile_change_pin").assertDoesNotExist()

        ClientFlags.set { it.copy(nfc = true) }
        waitForIdle()
        onNodeWithText(text = "profile_change_pin").assertDoesNotExist()

        dependency.get().database.accountQueries.upsertAccount(Account = FakeData.adminAccount.copy(tagCreatedAt = now(), modifiedAt = now()).toAccountSchema())
        waitUntil { store.state.tagSet }
        onNodeWithText(text = "profile_change_pin").performScrollTo().performClick()
        assertEquals(expected = listOf(Screen.ChangePin), actual = router.backStack.toList())
    }

    /** Verifies that a logged in user sees their name and account settings, and that logging out turns the profile back into a guest one. */
    @Test
    fun logout() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = authenticationUseCases, translationUseCases = dependency.get().userGraph.useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        assertEquals(expected = FakeData.adminUser.name, actual = store.state.name)

        onNodeWithText(text = FakeData.adminUser.name).assertIsDisplayed()
        onNodeWithText(text = "profile_account").assertIsDisplayed()
        onNodeWithText(text = "profile_logout").performScrollTo().performClick()
        waitUntil { store.state.logoutDialogOpen }
        onNodeWithTag(testTag = "logout_dialog").assertIsDisplayed()

        onNodeWithText(text = "logout_dialog_cancel").performClick()
        waitUntil { !store.state.logoutDialogOpen }
        assertFalse(actual = store.state.guest)

        onNodeWithText(text = "profile_logout").performScrollTo().performClick()
        waitUntil { store.state.logoutDialogOpen }
        onNodeWithText(text = "logout_dialog_confirm").performClick()

        waitUntil { store.state.guest }
        assertNull(actual = store.state.name)
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())
        onNodeWithText(text = "profile_account").assertDoesNotExist()
        assertTrue(actual = router.backStack.isEmpty())
    }

    /** Verifies that the language row opens a dialog listing the languages holding translations, and that applying one selects it as the app language until the system entry is selected. */
    @Test
    fun selectLanguage() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        val translationDao = dependency.get()
            .database
            .translationQueries
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        FakeData.translations.forEach { translationDao.upsertTranslation(Translation = it.toTranslationSchema()) }

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest && store.state.languages == listOf("en", "pt") }
        assertNull(actual = store.state.selectedLanguage)

        // The row shows the app language, so the language picked is the other one.
        val language = store.state.languages.first { it != store.state.language }
        onNodeWithTag(testTag = "language").performScrollTo().performClick()
        onNodeWithTag(testTag = "language_$language").performClick()
        assertNull(actual = store.state.selectedLanguage)
        onNodeWithText(text = "language_dialog_apply").performClick()

        waitUntil { store.state.selectedLanguage == language && store.state.language == language }
        assertEquals(expected = language, actual = Language.value)

        onNodeWithTag(testTag = "language_dialog").assertDoesNotExist()

        onNodeWithTag(testTag = "language").performScrollTo().performClick()
        onNodeWithTag(testTag = "language_system").performClick()
        onNodeWithText(text = "language_dialog_apply").performClick()

        waitUntil { store.state.selectedLanguage == null }
    }

    /** Verifies that the theme row opens a dialog listing the theme modes, and that applying one displays it and saves it, while dismissing the dialog changes nothing. */
    @Test
    fun selectTheme() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }
        assertEquals(expected = ThemeMode.SYSTEM, actual = store.state.themeMode)

        onNodeWithTag(testTag = "theme").performScrollTo().performClick()
        onNodeWithTag(testTag = "theme_dark").performClick()
        onNodeWithText(text = "theme_dialog_cancel").performClick()
        onNodeWithTag(testTag = "theme_dialog").assertDoesNotExist()
        assertEquals(expected = ThemeMode.SYSTEM, actual = ThemeCache.value.mode)

        onNodeWithTag(testTag = "theme").performScrollTo().performClick()
        onNodeWithTag(testTag = "theme_dark").performClick()
        onNodeWithText(text = "theme_dialog_apply").performClick()

        waitUntil { store.state.themeMode == ThemeMode.DARK }
        assertEquals(expected = ThemeMode.DARK, actual = ThemeCache.value.mode)
        onNodeWithTag(testTag = "theme_dialog").assertDoesNotExist()
        waitUntil { AppFile.theme.cacheFlow.value?.mode == ThemeMode.DARK }
    }

    /** Verifies that the device section lists only NFC and the device location, each while its client flag is on, with the switch disabled for hardware the device lacks. */
    @Test
    fun hardwareFollowsFlagsAndAvailability() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        ClientFlags.set { it.copy(nfc = true, camera = true, audio = true, locationCapture = true) }

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI {
            CompositionLocalProvider(
                LocalNfcController provides FakeNfcController(),
                LocalDeviceLocationProvider provides DeviceLocationProvider(),
            ) {
                UserProfileScreen(store = store)
            }
        }

        waitUntil { !store.state.guest }
        onNodeWithTag(testTag = "hardware_nfc").performScrollTo().assertIsDisplayed()
        onNodeWithTag(testTag = "hardware_nfc_switch").assertIsEnabled().assertIsOn()
        onNodeWithTag(testTag = "hardware_location").performScrollTo().assertIsDisplayed()
        onNodeWithTag(testTag = "hardware_location_switch").assertIsNotEnabled()
        onNodeWithTag(testTag = "hardware_camera").assertDoesNotExist()
        onNodeWithTag(testTag = "hardware_audio").assertDoesNotExist()

        ClientFlags.set { it.copy(nfc = false) }
        waitForIdle()

        onNodeWithTag(testTag = "hardware_nfc").assertDoesNotExist()
    }

    /** Verifies that a hardware switch turns the hardware off and on again for the current user. */
    @Test
    fun hardwareSwitch() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        ClientFlags.set { it.copy(nfc = true) }

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI {
            CompositionLocalProvider(LocalNfcController provides FakeNfcController()) {
                UserProfileScreen(store = store)
            }
        }

        waitUntil { !store.state.guest }
        assertTrue(actual = Hardware.NFC.enabled)

        onNodeWithTag(testTag = "hardware_nfc_switch").performScrollTo().performClick()
        waitUntil { Hardware.NFC in store.state.disabledHardware }
        assertFalse(actual = Hardware.NFC.enabled)
        onNodeWithTag(testTag = "hardware_nfc_switch").assertIsOff()

        onNodeWithTag(testTag = "hardware_nfc_switch").performClick()
        waitUntil { Hardware.NFC !in store.state.disabledHardware }
        assertTrue(actual = Hardware.NFC.enabled)
    }

    /** Verifies that reset asks for confirmation first, and that cancelling closes the dialog without resetting. */
    @Test
    fun resetAsksForConfirmation() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        onNodeWithTag(testTag = "reset_dialog").assertDoesNotExist()

        onNodeWithText(text = "profile_reset").performScrollTo().performClick()
        waitUntil { store.state.resetDialogOpen }
        onNodeWithTag(testTag = "reset_dialog").assertIsDisplayed()
        onNodeWithText(text = "reset_dialog_text").assertIsDisplayed()

        onNodeWithText(text = "reset_dialog_cancel").performClick()
        waitUntil { !store.state.resetDialogOpen }
        onNodeWithTag(testTag = "reset_dialog").assertDoesNotExist()
        assertFalse(actual = store.state.guest)
    }

    /** Verifies that a guest gets the NFC switch while its client flag is on, but neither the notifications row nor the device location. */
    @Test
    fun guestHardware() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        ClientFlags.set { it.copy(nfc = true, locationCapture = true, notifications = true) }

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI {
            CompositionLocalProvider(LocalNfcController provides FakeNfcController()) {
                UserProfileScreen(store = store)
            }
        }

        assertTrue(actual = store.state.guest)
        onNodeWithTag(testTag = "profile_notifications").assertDoesNotExist()
        onNodeWithTag(testTag = "hardware_nfc_switch").performScrollTo().assertIsEnabled().assertIsOn()
        onNodeWithTag(testTag = "hardware_location").assertDoesNotExist()
    }

    /** Verifies that the notifications row of a logged in user shows while the notifications client flag is on, and opens the notification preferences screen. */
    @Test
    fun notificationsOpensNotificationPreferences() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        onNodeWithTag(testTag = "profile_notifications").assertDoesNotExist()

        ClientFlags.set { it.copy(notifications = true) }
        waitForIdle()

        onNodeWithTag(testTag = "profile_notifications").performScrollTo().performClick()
        assertEquals(expected = listOf<Screen>(Screen.NotificationPreferences), actual = router.backStack.toList())
    }

    /** Verifies that the jobs row of a logged in user shows while the jobs client flag is on, and opens the jobs screen. */
    @Test
    fun jobsOpensJobs() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest }
        onNodeWithTag(testTag = "profile_jobs").assertDoesNotExist()

        ClientFlags.set { it.copy(jobs = true) }
        waitForIdle()

        onNodeWithTag(testTag = "profile_jobs").performScrollTo().performClick()
        assertEquals(expected = listOf<Screen>(Screen.Jobs), actual = router.backStack.toList())
    }

    /** Verifies that the account details row is hidden for a guest, and opens the account of the logged in user. */
    @Test
    fun accountDetailsOpensTheOwnAccount() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }
        onNodeWithTag(testTag = "profile_account_details").assertDoesNotExist()

        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        waitUntil(timeoutMillis = 10_000) { !store.state.guest }

        onNodeWithTag(testTag = "profile_account_details").performScrollTo().performClick()
        assertEquals(expected = listOf<Screen>(Screen.Account(uuid = FakeData.adminUser.uuid.toString())), actual = router.backStack.toList())
    }

    /** Verifies that the app version opens the easter egg screen only while the easter eggs client flag is enabled. */
    @Test
    fun appVersionOpensEasterEgg() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        onNodeWithTag(testTag = "app_version").performScrollTo().performClick()
        assertTrue(actual = router.backStack.isEmpty())

        ClientFlags.set { it.copy(easterEggs = true) }
        waitForIdle()

        onNodeWithTag(testTag = "app_version").performClick()
        assertEquals(expected = listOf(Screen.EasterEgg), actual = router.backStack.toList())
    }

    /** Verifies that the back button shows while there is a screen to return to, and returns to it. */
    @Test
    fun backReturnsToThePreviousScreen() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        router.navigate(screen = Screen.Home)
        router.navigate(screen = Screen.UserProfile)

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        onNodeWithTag(testTag = "action_back").performClick()
        waitForIdle()

        assertEquals(expected = listOf(Screen.Home), actual = router.backStack.toList())
    }

    /** Verifies that dismissing the language dialog closes it without changing the app language. */
    @Test
    fun dismissLanguageDialog() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        val translationDao = dependency.get()
            .database
            .translationQueries
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        FakeData.translations.forEach { translationDao.upsertTranslation(Translation = it.toTranslationSchema()) }

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI { UserProfileScreen(store = store) }

        waitUntil { !store.state.guest && store.state.languages.isNotEmpty() }
        onNodeWithTag(testTag = "language").performScrollTo().performClick()
        waitUntil { store.state.languageDialogOpen }

        store.send(action = UserProfileScreenAction.DismissLanguageDialog)
        waitUntil { !store.state.languageDialogOpen }

        onNodeWithTag(testTag = "language_dialog").assertDoesNotExist()
        assertNull(actual = store.state.selectedLanguage)
    }

    /** Verifies that the device location switch turns the location off and on again for the current user. */
    @Test
    fun locationSwitch() = runUITest {
        val useCases = dependency.get()
            .userGraph
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        ClientFlags.set { it.copy(locationCapture = true) }

        val store = store { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) }

        setUI {
            CompositionLocalProvider(LocalDeviceLocationProvider provides FakeDeviceLocationProvider()) {
                UserProfileScreen(store = store)
            }
        }

        waitUntil { !store.state.guest }
        onNodeWithTag(testTag = "hardware_location_switch").performScrollTo().assertIsEnabled().performClick()
        waitUntil { Hardware.LOCATION in store.state.disabledHardware }
        assertFalse(actual = Hardware.LOCATION.enabled)

        onNodeWithTag(testTag = "hardware_location_switch").performClick()
        waitUntil { Hardware.LOCATION !in store.state.disabledHardware }
        assertTrue(actual = Hardware.LOCATION.enabled)
    }
}
