package com.app.builder.ui.navigation.help

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class HelpScreenTest: TestCase() {

    /** Verifies that the help screen explains every status icon. */
    @Test
    fun explainsEveryStatusIcon() = runUITest {
        setUI { HelpScreen() }

        onNodeWithText(text = "help_status_icons").assertIsDisplayed()
        listOf("help_session_expired", "help_not_synced", "help_clock_untrusted").forEach { tag ->
            onNodeWithTag(testTag = tag).assertIsDisplayed()
            onNodeWithText(text = "${tag}_description").assertIsDisplayed()
        }
    }

    /** Verifies that the help screen explains every button of the top action bar. */
    @Test
    fun explainsEveryButton() = runUITest {
        setUI { HelpScreen() }

        onNodeWithText(text = "help_buttons").performScrollTo().assertIsDisplayed()
        listOf(
            "help_back", "help_login", "help_add", "help_edit", "help_save", "help_cancel", "help_delete", "help_restore", "help_filters", "help_search",
            "help_search_properties", "help_sort_direction", "help_sort_property", "help_visible_properties", "help_show_deleted"
        ).forEach { tag ->
            onNodeWithTag(testTag = tag).performScrollTo().assertIsDisplayed()
            onNodeWithText(text = "${tag}_description").assertIsDisplayed()
        }
    }

    /** Verifies that the help screen explains every state of the account button of a user. */
    @Test
    fun explainsEveryAccountState() = runUITest {
        setUI { HelpScreen() }

        onNode(matcher = hasScrollToNodeAction()).performScrollToNode(matcher = hasText(text = "help_account"))
        onNodeWithText(text = "help_account").assertIsDisplayed()
        listOf("help_account_active", "help_account_inactive", "help_account_none").forEach { tag ->
            onNodeWithTag(testTag = tag).performScrollTo().assertIsDisplayed()
            onNodeWithText(text = "${tag}_description").assertIsDisplayed()
        }
    }

    /** Verifies that the back button pops the help screen off the back stack. */
    @Test
    fun backReturnsToThePreviousScreen() = runUITest {
        router.navigate(screen = Screen.UserProfile)
        router.navigate(screen = Screen.Help)

        setUI { HelpScreen() }

        onNodeWithTag(testTag = "action_back").assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(expected = listOf(Screen.UserProfile), actual = router.backStack.toList())
    }
}
