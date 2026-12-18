package com.app.builder.ui.navigation.splash

import kotlin.test.Test
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.app.builder.test.TestCase

class SplashScreenTest: TestCase() {

    /** Verifies that the splash screen displays the app logo, a progress bar at the fraction loaded and its percentage, without an action bar or a navigation bar. */
    @Test
    fun splashScreen() = runUITest {
        setUI {
            SplashScreen(progress = 0.5f)
        }
        waitForIdle()

        onNodeWithTag(testTag = "splash_logo").assertIsDisplayed()
        onNode(matcher = hasProgressBarRangeInfo(rangeInfo = ProgressBarRangeInfo(current = 0.5f, range = 0f..1f))).assertIsDisplayed()
        onNodeWithText(text = "50%").assertIsDisplayed()
        onNodeWithTag(testTag = "action_bar").assertDoesNotExist()
        onNodeWithTag(testTag = "navigation_bar").assertDoesNotExist()
    }
}
