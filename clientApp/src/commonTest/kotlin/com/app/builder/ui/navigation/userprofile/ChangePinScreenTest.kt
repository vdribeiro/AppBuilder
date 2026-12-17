package com.app.builder.ui.navigation.userprofile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.data.http.LOCKED_CURRENT_PIN
import com.app.builder.data.http.REFUSED_PIN
import com.app.builder.data.http.WRONG_CURRENT_PIN
import com.app.builder.domain.Account
import com.app.builder.domain.LoginMethod
import com.app.builder.domain.TagLoginTier
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.authentication.toAccountSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class ChangePinScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /**
     * Logs the admin in, stores [account] as its account, and opens the change PIN screen from the profile.
     *
     * @param account The account of the admin to store once logged in.
     * @return The authentication use cases backing the screen.
     */
    private suspend fun loggedIn(account: Account = FakeData.adminAccount): AuthenticationUseCases {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        authenticationUseCases.login(credentials = FakeData.adminCredentials)
        dependency.get().database.accountQueries.upsertAccount(Account = account.toAccountSchema())
        router.navigate(screen = Screen.UserProfile)
        router.navigate(screen = Screen.ChangePin)
        return authenticationUseCases
    }

    /** Verifies that an account without a PIN is warned about it and can't remove one, that the PIN keeps digits only, that the submit button stays disabled until the password is filled, the PIN is complete and its confirmation matches, then submits on click and leaves the screen. */
    @Test
    fun changePin() = runUITest {
        val authenticationUseCases = loggedIn()
        val store = store { ChangePinScreenStore(state = ChangePinScreenState(), router = router, authenticationUseCases = authenticationUseCases) }

        setUI { ChangePinScreen(store = store) }

        waitUntil { store.state.userUuid == FakeData.adminUser.uuid }
        onNodeWithTag(testTag = "pin_status").assertTextEquals("change_pin_none")
        onNodeWithTag(testTag = "remove_pin").assertDoesNotExist()
        onNodeWithTag(testTag = "change_pin").assertIsDisplayed().assertIsNotEnabled()

        onNodeWithTag(testTag = "password").performTextInput(text = FakeData.adminCredentials.password)
        onNodeWithTag(testTag = "new_pin").performTextInput(text = "12a34")
        waitUntil { store.state.pin == "1234" }
        onNodeWithTag(testTag = "change_pin").assertIsNotEnabled()

        onNodeWithTag(testTag = "new_pin").performTextReplacement(text = "1234567")
        waitUntil { store.state.pin == "123456" }
        onNodeWithTag(testTag = "confirm_pin").performTextInput(text = "654321")
        onNodeWithTag(testTag = "change_pin").assertIsNotEnabled()

        onNodeWithTag(testTag = "confirm_pin").performTextReplacement(text = "123456")
        onNodeWithTag(testTag = "change_pin").assertIsEnabled().performClick()

        waitUntil(timeoutMillis = 10_000) { router.backStack.toList() == listOf(Screen.UserProfile) }
        assertNull(actual = store.state.message)
    }

    /** Verifies that an account with a PIN says so and can remove it with the password alone, leaving the screen. */
    @Test
    fun removePin() = runUITest {
        val authenticationUseCases = loggedIn(account = FakeData.adminAccount.copy(pinSetAt = now(), modifiedAt = now()))
        val store = store { ChangePinScreenStore(state = ChangePinScreenState(), router = router, authenticationUseCases = authenticationUseCases) }

        setUI { ChangePinScreen(store = store) }

        waitUntil { store.state.removable }
        onNodeWithTag(testTag = "pin_status").assertTextEquals("change_pin_set")
        onNodeWithTag(testTag = "remove_pin").assertIsDisplayed().assertIsNotEnabled()

        onNodeWithTag(testTag = "password").performTextInput(text = FakeData.adminCredentials.password)
        onNodeWithTag(testTag = "remove_pin").assertIsEnabled().performClick()

        waitUntil(timeoutMillis = 10_000) { router.backStack.toList() == listOf(Screen.UserProfile) }
        assertNull(actual = store.state.message)
    }

    /** Verifies that the PIN of an account whose minimum tier requires one can't be removed. */
    @Test
    fun requiredPinIsNotRemovable() = runUITest {
        val authenticationUseCases = loggedIn(account = FakeData.adminAccount.copy(pinSetAt = now(), minTagLoginTier = TagLoginTier.PIN, modifiedAt = now()))
        val store = store { ChangePinScreenStore(state = ChangePinScreenState(), router = router, authenticationUseCases = authenticationUseCases) }

        setUI { ChangePinScreen(store = store) }

        waitUntil { store.state.pinSet }
        assertFalse(actual = store.state.removable)
        onNodeWithTag(testTag = "remove_pin").assertDoesNotExist()

        store.send(action = ChangePinScreenAction.UpdatePassword(password = FakeData.adminCredentials.password))
        store.send(action = ChangePinScreenAction.Remove)
        waitForIdle()
        assertEquals(expected = listOf(Screen.UserProfile, Screen.ChangePin), actual = router.backStack.toList())
    }

    /** Verifies that a wrong password, a PIN the server refuses and a change without a connection each keep the screen open and show why, in a message that can be dismissed. */
    @Test
    fun failedPinChange() = runUITest {
        val authenticationUseCases = loggedIn()
        val store = store { ChangePinScreenStore(state = ChangePinScreenState(), router = router, authenticationUseCases = authenticationUseCases) }

        setUI { ChangePinScreen(store = store) }

        waitUntil { store.state.userUuid == FakeData.adminUser.uuid }
        onNodeWithTag(testTag = "password").performTextInput(text = "wrong_password")
        onNodeWithTag(testTag = "new_pin").performTextInput(text = "123456")
        onNodeWithTag(testTag = "confirm_pin").performTextInput(text = "123456")
        onNodeWithTag(testTag = "change_pin").performClick()
        waitUntil(timeoutMillis = 10_000) { store.state.message == "password_wrong" && store.state.messageArgs == persistentListOf("2") }
        assertFalse(actual = store.state.loading)

        onNodeWithTag(testTag = "password").performTextReplacement(text = FakeData.adminCredentials.password)
        onNodeWithTag(testTag = "new_pin").performTextReplacement(text = REFUSED_PIN)
        onNodeWithTag(testTag = "confirm_pin").performTextReplacement(text = REFUSED_PIN)
        onNodeWithTag(testTag = "change_pin").performClick()
        waitUntil(timeoutMillis = 10_000) { store.state.message == "change_pin_invalid" && store.state.messageArgs == persistentListOf("6") }

        ClientFlags.set { it.copy(http = false) }
        onNodeWithTag(testTag = "change_pin").performClick()
        waitUntil(timeoutMillis = 10_000) { store.state.message == "change_pin_failed" }
        assertTrue(actual = store.state.password.isNotEmpty())
        assertEquals(expected = listOf(Screen.UserProfile, Screen.ChangePin), actual = router.backStack.toList())

        store.send(action = ChangePinScreenAction.DismissMessage)
        assertNull(actual = store.state.message)
    }

    /** Verifies that an account that can't log in with a password proves the change with its current PIN instead, tells the attempts left after a wrong one and that it is locked after too many, and changes the PIN with the right one. */
    @Test
    fun tagOnlyAccountProvesWithTheCurrentPin() = runUITest {
        val authenticationUseCases = loggedIn(account = FakeData.adminAccount.copy(loginMethods = setOf(LoginMethod.TAG), pinSetAt = now(), modifiedAt = now()))
        val store = store { ChangePinScreenStore(state = ChangePinScreenState(), router = router, authenticationUseCases = authenticationUseCases) }

        setUI { ChangePinScreen(store = store) }

        waitUntil { store.state.pinSet && !store.state.passwordAllowed }
        onNodeWithTag(testTag = "password").assertDoesNotExist()
        onNodeWithTag(testTag = "current_pin").assertIsDisplayed()
        onNodeWithTag(testTag = "new_pin").performTextInput(text = "123456")
        onNodeWithTag(testTag = "confirm_pin").performTextInput(text = "123456")
        onNodeWithTag(testTag = "change_pin").assertIsNotEnabled()

        onNodeWithTag(testTag = "current_pin").performTextInput(text = WRONG_CURRENT_PIN)
        onNodeWithTag(testTag = "change_pin").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 10_000) { store.state.message == "login_pin_wrong" && store.state.messageArgs == persistentListOf("2") }
        assertTrue(actual = store.state.currentPin.isEmpty())

        onNodeWithTag(testTag = "current_pin").performTextInput(text = LOCKED_CURRENT_PIN)
        onNodeWithTag(testTag = "change_pin").performClick()
        waitUntil(timeoutMillis = 10_000) { store.state.message == "change_pin_locked" }

        onNodeWithTag(testTag = "current_pin").performTextInput(text = "654321")
        onNodeWithTag(testTag = "change_pin").performClick()
        waitUntil(timeoutMillis = 10_000) { router.backStack.toList() == listOf(Screen.UserProfile) }
    }

    /** Verifies that an account that can't log in with a password and has no PIN yet sets its first PIN without any proof. */
    @Test
    fun tagOnlyAccountSetsItsFirstPin() = runUITest {
        val authenticationUseCases = loggedIn(account = FakeData.adminAccount.copy(loginMethods = setOf(LoginMethod.TAG), modifiedAt = now()))
        val store = store { ChangePinScreenStore(state = ChangePinScreenState(), router = router, authenticationUseCases = authenticationUseCases) }

        setUI { ChangePinScreen(store = store) }

        waitUntil { store.state.userUuid == FakeData.adminUser.uuid && !store.state.passwordAllowed }
        onNodeWithTag(testTag = "password").assertDoesNotExist()
        onNodeWithTag(testTag = "current_pin").assertDoesNotExist()
        onNodeWithTag(testTag = "new_pin").performTextInput(text = "123456")
        onNodeWithTag(testTag = "confirm_pin").performTextInput(text = "123456")
        onNodeWithTag(testTag = "change_pin").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 10_000) { router.backStack.toList() == listOf(Screen.UserProfile) }
    }

    /** Verifies that the change PIN state and its actions print without the password or any PIN. */
    @Test
    fun toStringMasksThePasswordAndThePins() = runUnitTest {
        val printed = listOf(
            ChangePinScreenState(password = "secret_1", pin = "secret_2", confirmPin = "secret_3", currentPin = "secret_4").toString(),
            ChangePinScreenAction.UpdateCurrentPin(pin = "secret_4").toString(),
            ChangePinScreenAction.UpdatePassword(password = "secret_1").toString(),
            ChangePinScreenAction.UpdatePin(pin = "secret_2").toString(),
            ChangePinScreenAction.UpdateConfirmPin(pin = "secret_3").toString(),
        )

        printed.forEach { text -> assertFalse(actual = text.contains(other = "secret_"), message = text) }
    }
}
