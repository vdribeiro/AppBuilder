package com.app.builder.ui.navigation.splash

import kotlin.test.Test
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import com.app.builder.test.TestCase

class SplashScreenTest: TestCase() {

    /** Verifies that the splash screen displays the app logo, without an action bar or a navigation bar. */
    @Test
    fun splashScreen() = runUITest {
        setUI {
            SplashScreen()
        }

        onNodeWithTag(testTag = "splash_logo").assertIsDisplayed()
        onNodeWithTag(testTag = "action_bar").assertDoesNotExist()
        onNodeWithTag(testTag = "navigation_bar").assertDoesNotExist()
    }
}
