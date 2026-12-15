package com.app.builder.ui.navigation.login

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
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
import com.app.builder.data.http.TEMPORARY_PASSWORD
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

        setUI { LoginScreen(store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }) }

        onNodeWithTag(testTag = "password").performTextInput(text = "secret")
        onNodeWithTag(testTag = "password").assertTextEquals("••••••")

        onNodeWithContentDescription(label = "text_field_show_password").performClick()
        onNodeWithTag(testTag = "password").assertTextEquals("secret")

        onNodeWithContentDescription(label = "text_field_hide_password").performClick()
        onNodeWithTag(testTag = "password").assertTextEquals("••••••")
        onNodeWithContentDescription(label = "text_field_show_password").assertIsDisplayed()
    }

    /** Verifies that a login refused as a disabled account, refused as rate limited, answered with a server error, or left without an answer shows why. */
    @Test
    fun loginFailureMessages() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val store = store { LoginScreenStore(state = LoginScreenState(), authenticationUseCases = authenticationUseCases) }
        store.send(action = LoginScreenAction.UpdatePassword(password = "password"))

        listOf("disabled_user" to "login_account_disabled", "rate_limited_user" to "login_too_many_attempts", "failing_user" to "login_failed").forEach { (username, message) ->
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
}
