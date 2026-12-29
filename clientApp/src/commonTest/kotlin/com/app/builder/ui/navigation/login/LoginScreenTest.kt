package com.app.builder.ui.navigation.login

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.http.LOCKED_TAG_SECRET
import com.app.builder.data.http.PIN_TAG_SECRET
import com.app.builder.data.http.ServerAddress
import com.app.builder.data.http.TAG_PIN
import com.app.builder.data.http.TAG_SECRET
import com.app.builder.data.http.TEMPORARY_PASSWORD
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.deeplink.DeepLink
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class LoginScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies that the login button stays disabled until both username and password are filled, then submits on click and logs the user in. */
    @Test
    fun loginScreen() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases

        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }

        setUI { LoginScreen(store = store) }

        assertTrue(actual = router.backStack.isEmpty())
        assertFalse(actual = store.state.loading)
        assertTrue(actual = store.state.username.isBlank())
        assertTrue(actual = store.state.password.isBlank())

        onNodeWithText(text = "login_app_name").assertIsDisplayed()

        onNodeWithText(text = "login_username").assertIsDisplayed()
        onNodeWithTag(testTag = "username").assertIsDisplayed()

        onNodeWithText(text = "login_password").assertIsDisplayed()
        onNodeWithTag(testTag = "password").assertIsDisplayed()

        onNodeWithTag(testTag = "login").assertIsDisplayed()
        onNodeWithTag(testTag = "login").assertIsNotEnabled()

        onNodeWithTag(testTag = "username").performTextInput(text = FakeData.adminCredentials.username)
        onNodeWithTag(testTag = "login").assertIsNotEnabled()
        assertTrue(actual = store.state.username.isNotEmpty())

        onNodeWithTag(testTag = "password").performTextInput(text = FakeData.adminCredentials.password)
        onNodeWithTag(testTag = "login").assertIsEnabled()
        assertTrue(actual = store.state.password.isNotEmpty())

        onNodeWithTag(testTag = "login").performClick()
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) { !store.state.loading }
        assertFalse(actual = store.state.loading)
        assertEquals(expected = FakeData.adminUser.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
    }

    /** Verifies that a temporary password shows the new password fields, that the button needs a matching confirmation, and that submitting replaces the temporary password and logs the user in. */
    @Test
    fun temporaryPasswordAsksForANewOne() = runUITest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }
        setUI { LoginScreen(store = store) }

        onNodeWithTag(testTag = "username").performTextInput(text = FakeData.credentials.username)
        onNodeWithTag(testTag = "password").performTextInput(text = TEMPORARY_PASSWORD)
        onNodeWithTag(testTag = "new_password").assertDoesNotExist()
        onNodeWithTag(testTag = "login").performClick()

        waitUntil(timeoutMillis = 10_000) { store.state.passwordChangeRequired && !store.state.loading }
        assertEquals(expected = "login_password_change_required", actual = store.state.message)
        onNodeWithTag(testTag = "password_change_required").assertIsDisplayed()
        onNodeWithText(text = "login_temporary_password").assertIsDisplayed()
        onNodeWithTag(testTag = "login").assertIsNotEnabled()

        onNodeWithTag(testTag = "new_password").performTextInput(text = FakeData.credentials.password)
        onNodeWithTag(testTag = "confirm_password").performTextInput(text = "different")
        onNodeWithTag(testTag = "login").assertIsNotEnabled()
        onNodeWithTag(testTag = "confirm_password").performTextReplacement(text = FakeData.credentials.password)
        onNodeWithTag(testTag = "login").assertIsEnabled().performClick()

        waitUntil(timeoutMillis = 10_000) { !store.state.passwordChangeRequired && !store.state.loading }
        assertNull(actual = store.state.message)
        assertEquals(expected = FakeData.user.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
    }

    /** Verifies that a refused new password keeps asking for one and shows why, and that changing the username stops asking for it. */
    @Test
    fun refusedNewPassword() = runUITest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(username = FakeData.credentials.username, password = TEMPORARY_PASSWORD, passwordChangeRequired = true), authenticationUseCases = authenticationUseCases) }
        setUI { LoginScreen(store = store) }

        onNodeWithTag(testTag = "new_password").performTextInput(text = "short")
        onNodeWithTag(testTag = "confirm_password").performTextInput(text = "short")
        onNodeWithTag(testTag = "login").performClick()

        waitUntil(timeoutMillis = 10_000) { store.state.message == "password_too_short" }
        assertTrue(actual = store.state.passwordChangeRequired)
        assertEquals(expected = listOf("10"), actual = store.state.messageArgs.toList())
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())

        onNodeWithTag(testTag = "username").performTextInput(text = "x")
        waitForIdle()
        assertFalse(actual = store.state.passwordChangeRequired)
        onNodeWithTag(testTag = "new_password").assertDoesNotExist()
    }

    /** Verifies that a refused login keeps the user logged out and shows why, in a message that can be dismissed. */
    @Test
    fun refusedLogin() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }

        setUI { LoginScreen(store = store) }

        onNodeWithTag(testTag = "username").performTextInput(text = FakeData.adminCredentials.username)
        onNodeWithTag(testTag = "password").performTextInput(text = "wrong_password")
        onNodeWithTag(testTag = "login").performClick()

        waitUntil(timeoutMillis = 10_000) { store.state.message == "login_wrong_credentials" }
        assertFalse(actual = store.state.loading)
        onNodeWithText(text = "login_wrong_credentials").assertIsDisplayed()
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())

        store.send(action = LoginScreenAction.DismissMessage)
        waitUntil { store.state.message == null }
    }

    /** Verifies that the password is masked until its show button is clicked, and masked again once its hide button is clicked. */
    @Test
    fun showAndHidePassword() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases

        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }
        setUI { LoginScreen(store = store) }

        onNodeWithTag(testTag = "password").performTextInput(text = "secret")
        onNodeWithTag(testTag = "password").assertTextEquals("secret").assert(matcher = SemanticsMatcher.expectValue(key = SemanticsProperties.IsPasswordObfuscated, expectedValue = true))

        onNodeWithContentDescription(label = "text_field_show_password").performClick()
        onNodeWithTag(testTag = "password").assertTextEquals("secret").assert(matcher = SemanticsMatcher.expectValue(key = SemanticsProperties.IsPasswordObfuscated, expectedValue = false))

        onNodeWithContentDescription(label = "text_field_hide_password").performClick()
        onNodeWithTag(testTag = "password").assertTextEquals("secret").assert(matcher = SemanticsMatcher.expectValue(key = SemanticsProperties.IsPasswordObfuscated, expectedValue = true))
        onNodeWithContentDescription(label = "text_field_show_password").assertIsDisplayed()
    }

    /** Verifies that a login refused as a disabled account, refused as rate limited, answered with a server error, refused for an account that can't log in with a password, or left without an answer shows why. */
    @Test
    fun loginFailureMessages() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }
        store.send(action = LoginScreenAction.UpdatePassword(password = "password"))

        listOf("disabled_user" to "login_account_disabled", "rate_limited_user" to "login_too_many_attempts", "failing_user" to "login_failed", "tag_only_user" to "login_method_not_allowed").forEach { [username, message] ->
            store.send(action = LoginScreenAction.UpdateUsername(username = username))
            store.send(action = LoginScreenAction.Submit)

            store.stateFlow.first { !it.loading && it.message == message }
        }

        ClientFlags.set { it.copy(http = false) }
        store.send(action = LoginScreenAction.Submit)
        store.stateFlow.first { !it.loading && it.message == "login_no_connection" }
    }

    /** Verifies that the login state and the password actions print without any password. */
    @Test
    fun toStringMasksThePasswords() = runUnitTest {
        val state = LoginScreenState(username = "jane", password = "secret_1", passwordChangeRequired = true, newPassword = "secret_2", confirmPassword = "secret_3")
        val printed = listOf(
            state.toString(),
            LoginScreenAction.UpdatePassword(password = "secret_1").toString(),
            LoginScreenAction.UpdateNewPassword(newPassword = "secret_2").toString(),
            LoginScreenAction.UpdateConfirmPassword(confirmPassword = "secret_3").toString(),
        )

        printed.forEach { text -> assertFalse(actual = text.contains(other = "secret_"), message = text) }
        assertTrue(actual = state.toString().contains(other = "jane"))
    }

    /** Verifies that a pending login deep link is consumed by the screen and logs in with its tag. */
    @Test
    fun tagLogsIn() = runUITest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }
        DeepLink.send(deepLink = DeepLink.Login(userUuid = FakeData.adminUser.uuid, secret = TAG_SECRET))
        setUI { LoginScreen(store = store) }

        waitUntil(timeoutMillis = 10_000) { DeepLink.deepLink.value == null && !store.state.loading && store.state.tag == null }
        assertNull(actual = store.state.message)
        assertFalse(actual = store.state.pinRequired)
        assertEquals(expected = FakeData.adminUser.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
    }

    /** Verifies that a tag whose login needs a PIN shows only the PIN field, keeps digits only, tells the attempts left after a wrong PIN, logs in with the right one, and that going back to the password drops the tag. */
    @Test
    fun tagAsksForItsPin() = runUITest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }
        setUI { LoginScreen(store = store) }
        DeepLink.send(deepLink = DeepLink.Login(userUuid = FakeData.adminUser.uuid, secret = PIN_TAG_SECRET))

        waitUntil(timeoutMillis = 10_000) { store.state.pinRequired && !store.state.loading }
        assertNull(actual = store.state.message)
        onNodeWithTag(testTag = "pin_required").assertIsDisplayed()
        onNodeWithTag(testTag = "username").assertDoesNotExist()
        onNodeWithTag(testTag = "password").assertDoesNotExist()
        onNodeWithTag(testTag = "login").assertIsNotEnabled()

        onNodeWithTag(testTag = "pin").performTextInput(text = "00a00000")
        waitUntil { store.state.pin == "000000" }
        onNodeWithTag(testTag = "login").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 10_000) { !store.state.loading && store.state.message == "login_pin_wrong" }
        assertEquals(expected = listOf("2"), actual = store.state.messageArgs.toList())
        assertTrue(actual = store.state.pinRequired && store.state.pin.isEmpty())
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())

        onNodeWithTag(testTag = "pin_cancel").performClick()
        waitUntil { !store.state.pinRequired && store.state.tag == null }
        onNodeWithTag(testTag = "username").assertIsDisplayed()

        DeepLink.send(deepLink = DeepLink.Login(userUuid = FakeData.adminUser.uuid, secret = PIN_TAG_SECRET))
        waitUntil(timeoutMillis = 10_000) { store.state.pinRequired && !store.state.loading }
        onNodeWithTag(testTag = "pin").performTextInput(text = TAG_PIN)
        onNodeWithTag(testTag = "login").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 10_000) { !store.state.loading && !store.state.pinRequired }
        assertEquals(expected = FakeData.adminUser.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
    }

    /** Verifies that the tag of another user is ignored while a user is logged in on this device, while that user's own tag logs in. */
    @Test
    fun tagOfAnotherUserIsIgnoredWhileLoggedIn() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }
        authenticationUseCases.login(credentials = FakeData.credentials)

        store.send(action = LoginScreenAction.LoginWithTag(tagLogin = TagLogin(userUuid = FakeData.adminUser.uuid, secret = TAG_SECRET)))
        store.send(action = LoginScreenAction.LoginWithTag(tagLogin = TagLogin(userUuid = FakeData.user.uuid, secret = PIN_TAG_SECRET)))
        store.stateFlow.first { it.pinRequired && !it.loading }

        assertEquals(expected = FakeData.user.uuid, actual = store.state.tag?.userUuid)
        assertEquals(expected = FakeData.user.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
    }

    /** Verifies that a tag the server refuses, a tag locked after too many wrong PINs, and a tag left without an answer each show why and are dropped, and that the tag and the PIN are masked when printed. */
    @Test
    fun tagLoginFailureMessages() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }

        listOf("unknown_secret" to "login_tag_rejected", LOCKED_TAG_SECRET to "login_tag_locked").forEach { [secret, message] ->
            store.send(action = LoginScreenAction.LoginWithTag(tagLogin = TagLogin(userUuid = FakeData.adminUser.uuid, secret = secret)))
            store.stateFlow.first { !it.loading && it.message == message && it.tag == null }
        }

        ClientFlags.set { it.copy(http = false) }
        store.send(action = LoginScreenAction.LoginWithTag(tagLogin = TagLogin(userUuid = FakeData.adminUser.uuid, secret = TAG_SECRET)))
        store.stateFlow.first { !it.loading && it.message == "login_tag_no_connection" && it.tag == null }

        val state = LoginScreenState(tag = TagLogin(userUuid = FakeData.adminUser.uuid, secret = "secret_1"), pinRequired = true, pin = "secret_2")
        val printed = listOf(
            state.toString(),
            LoginScreenAction.LoginWithTag(tagLogin = TagLogin(userUuid = FakeData.adminUser.uuid, secret = "secret_1")).toString(),
            LoginScreenAction.UpdatePin(pin = "secret_2").toString(),
        )
        printed.forEach { text -> assertFalse(actual = text.contains(other = "secret_"), message = text) }
    }

    /** Verifies that five taps on the app name open the server dialog with the current address, that an invalid address shows why, that an available server asks to confirm, and that canceling keeps the server. */
    @Test
    fun serverDialog() = runUITest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }
        setUI { LoginScreen(store = store) }

        repeat(times = 4) { onNodeWithTag(testTag = "app_name").performClick() }
        waitForIdle()
        assertNull(actual = store.state.serverDialog)
        onNodeWithTag(testTag = "app_name").performClick()
        waitUntil { store.state.serverDialog != null }
        assertEquals(expected = ServerAddress.value, actual = store.state.serverDialog?.address)
        onNodeWithTag(testTag = "server_dialog").assertIsDisplayed()

        onNodeWithTag(testTag = "server_address").performTextReplacement(text = "not an address")
        onNodeWithText(text = "login_server_save").performClick()
        waitUntil { store.state.serverDialog?.error == "login_server_invalid" }
        onNodeWithTag(testTag = "server_error").assertIsDisplayed()

        onNodeWithTag(testTag = "server_default").performClick()
        waitUntil { store.state.serverDialog?.address == ServerAddress.initialValue }

        onNodeWithTag(testTag = "server_address").performTextReplacement(text = "other.example.com")
        onNodeWithText(text = "login_server_save").performClick()
        waitUntil(timeoutMillis = 10_000) { store.state.serverDialog?.unsentChanges != null }
        assertEquals(expected = ServerDialogState(address = "https://other.example.com", unsentChanges = 0L), actual = store.state.serverDialog)
        onNodeWithTag(testTag = "server_confirm_dialog").assertIsDisplayed()

        onNodeWithText(text = "login_server_cancel").performClick()
        waitUntil { store.state.serverDialog == null }
        assertEquals(expected = ServerAddress.initialValue, actual = ServerAddress.value)
    }

    /** Verifies that a server that does not answer shows why and is not changed to, and that the address of the current server closes the dialog. */
    @Test
    fun unavailableServer() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }
        ClientFlags.set { it.copy(http = false) }

        store.send(action = LoginScreenAction.OpenServerDialog)
        store.send(action = LoginScreenAction.UpdateServerAddress(address = "other.example.com"))
        store.send(action = LoginScreenAction.SaveServer)
        store.stateFlow.first { it.serverDialog?.error == "login_server_unavailable" }
        assertNull(actual = store.state.serverDialog?.unsentChanges)

        store.send(action = LoginScreenAction.UseDefaultServer)
        store.send(action = LoginScreenAction.SaveServer)
        assertNull(actual = store.state.serverDialog)
    }
}
