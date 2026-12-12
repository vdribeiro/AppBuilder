package com.app.builder.ui.navigation.splash

import kotlin.test.Test
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.onNodeWithTag
import com.app.builder.test.TestCase

class SplashScreenTest: TestCase() {

    /** Verifies that the splash screen displays an indeterminate progress indicator, without an action bar or a navigation bar. */
    @Test
    fun splashScreen() = runUITest {
        setUI {
            SplashScreen()
        }

        onNode(matcher = hasProgressBarRangeInfo(rangeInfo = ProgressBarRangeInfo.Indeterminate)).assertIsDisplayed()
        onNodeWithTag(testTag = "action_bar").assertDoesNotExist()
        onNodeWithTag(testTag = "navigation_bar").assertDoesNotExist()
    }
}
