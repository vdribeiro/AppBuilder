package com.app.builder.ui.navigation.error

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation3.runtime.NavKey
import com.app.builder.Application
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.telemetry.Console
import com.app.builder.test.TestCase
import com.app.builder.ui.LocalApplicationState
import com.app.builder.ui.navigation.Screen

class ErrorScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(console = true, home = true, login = true, userProfile = true) }
    }

    /**
     * Renders the error screen on top of a back stack that already holds the home and task list screens, then taps its back button.
     *
     * @param error Whether the screen was reached because of an error.
     * @param appState The application state the screen is rendered in.
     * @return The back stack once the back button was handled.
     */
    private fun ComposeUiTest.navigateBack(error: Boolean, appState: Application.State): List<NavKey> {
        router.navigate(screen = Screen.Home)
        router.navigate(screen = Screen.TaskList)
        router.navigate(screen = Screen.Error(error = error))

        setUI(compositionValues = listOf(LocalApplicationState provides appState)) { ErrorScreen(store = store { ErrorScreenStore(state = ErrorScreenState(error = error)) }) }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "action_back").assertIsDisplayed().performClick()
        waitForIdle()

        return router.backStack.toList()
    }

    /** Verifies that leaving a feedback screen the user opened on purpose simply pops it off the back stack. */
    @Test
    fun backFromFeedback() = runUITest {
        assertEquals(expected = listOf(Screen.Home, Screen.TaskList), actual = navigateBack(error = false, appState = Application.State.AUTHENTICATED))
    }

    /** Verifies that leaving an error while loading restarts from the splash screen alone. */
    @Test
    fun backFromErrorWhileLoading() = runUITest {
        assertEquals(expected = listOf(Screen.Splash), actual = navigateBack(error = true, appState = Application.State.LOADING))
    }

    /** Verifies that leaving an error while unauthenticated restarts from the login screen alone when the home screen is disabled. */
    @Test
    fun backFromErrorWhileUnauthenticated() = runUITest {
        ClientFlags.set { it.copy(home = false) }

        assertEquals(expected = listOf(Screen.Login), actual = navigateBack(error = true, appState = Application.State.UNAUTHENTICATED))
    }

    /** Verifies that leaving an error while authenticated restarts from the user profile alone when the home screen is disabled. */
    @Test
    fun backFromErrorWhileAuthenticated() = runUITest {
        ClientFlags.set { it.copy(home = false) }

        assertEquals(expected = listOf(Screen.UserProfile), actual = navigateBack(error = true, appState = Application.State.AUTHENTICATED))
    }

    /** Verifies that leaving an error restarts from the home screen alone when it is enabled. */
    @Test
    fun backFromErrorToHome() = runUITest {
        assertEquals(expected = listOf(Screen.Home), actual = navigateBack(error = true, appState = Application.State.AUTHENTICATED))
    }

    /** Verifies that an error offers no way back when the start screen of the application state is the error screen itself. */
    @Test
    fun noBackFromErrorWithoutStartScreen() = runUITest {
        ClientFlags.set { it.copy(home = false, userProfile = false) }
        router.navigate(screen = Screen.Error(error = true))

        setUI(compositionValues = listOf(LocalApplicationState provides Application.State.AUTHENTICATED)) { ErrorScreen(store = store { ErrorScreenStore(state = ErrorScreenState(error = true)) }) }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "action_back").assertDoesNotExist()
    }

    /** Verifies that the console logs show while the console client flag is on and disappear when it turns off. */
    @Test
    fun logsFollowTheConsoleFlag() = runUITest {
        Console.feedback(message = "console_marker")

        val store = store { ErrorScreenStore(state = ErrorScreenState()) }
        setUI { ErrorScreen(store = store) }

        waitUntil { onAllNodesWithText(text = "console_marker", substring = true).fetchSemanticsNodes().isNotEmpty() }

        ClientFlags.set { it.copy(console = false) }

        waitUntil { onAllNodesWithText(text = "console_marker", substring = true).fetchSemanticsNodes().isEmpty() }
    }
}
