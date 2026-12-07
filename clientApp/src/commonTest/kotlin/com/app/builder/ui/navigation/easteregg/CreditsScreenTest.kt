package com.app.builder.ui.navigation.easteregg

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.AppInfo
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class CreditsScreenTest: TestCase() {

    /** Verifies that the credits show the app's name and every section's title. */
    @Test
    fun showsTheCredits() = runUITest {
        mainClock.autoAdvance = false

        setUI { CreditsScreen() }

        onNodeWithTag(testTag = "credits_roll").assertIsDisplayed()
        onNodeWithText(text = "credits_title").assertIsDisplayed()
        onNodeWithText(text = AppInfo.NAME).assertExists()
        listOf("credits_created_by", "credits_built_with", "credits_platforms", "credits_thanks").forEach { title ->
            onNodeWithText(text = title).assertExists()
        }
    }

    /** Verifies that the credits return to the previous screen once they have rolled to the end. */
    @Test
    fun returnsWhenTheRollEnds() = runUITest {
        router.navigate(screen = Screen.EasterEgg)
        router.navigate(screen = Screen.Credits)

        setUI { CreditsScreen() }

        waitUntil(timeoutMillis = 10_000) { router.backStack.toList() == listOf(Screen.EasterEgg) }
    }

    /** Verifies that the back button returns to the previous screen before the credits end. */
    @Test
    fun backReturnsToThePreviousScreen() = runUITest {
        mainClock.autoAdvance = false
        router.navigate(screen = Screen.EasterEgg)
        router.navigate(screen = Screen.Credits)

        setUI { CreditsScreen() }

        onNodeWithTag(testTag = "action_back").assertIsDisplayed().performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = listOf(Screen.EasterEgg), actual = router.backStack.toList())
    }
}
