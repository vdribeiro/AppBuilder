package com.app.builder.ui.navigation.appinuse

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase

class AppInUseScreenTest: TestCase() {

    /** Verifies that the screen tells the app is already open on this device, and that "Use here" calls back once. */
    @Test
    fun useHereCallsBack() = runUITest {
        var useHereCount = 0

        setUI { AppInUseScreen(onUseHere = { useHereCount++ }) }

        onNodeWithText(text = "The app is already open on this device").assertIsDisplayed()
        onNodeWithTag(testTag = "app_in_use_use_here").assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(expected = 1, actual = useHereCount)
    }
}
