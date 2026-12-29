package com.app.builder.ui.navigation.updaterequired

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.LocalReloadApp

class UpdateRequiredScreenTest: TestCase() {

    /** Verifies that the button opens the update link. */
    @Test
    fun updateOpensTheLink() = runUITest {
        val opened = mutableListOf<String>()
        val uriHandler = object: UriHandler {
            override fun openUri(uri: String) {
                opened.add(element = uri)
            }
        }

        setUI(compositionValues = listOf(LocalUriHandler provides uriHandler)) { UpdateRequiredScreen(link = "https://example.com") }

        onNodeWithText(text = "update_required_title").assertIsDisplayed()
        onNodeWithText(text = "update_required_update").assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(expected = listOf("https://example.com"), actual = opened)
    }

    /** Verifies that the button reloads the app when the platform can. */
    @Test
    fun reloadReloadsTheApp() = runUITest {
        var reloads = 0

        setUI(compositionValues = listOf(LocalReloadApp provides { reloads++ })) { UpdateRequiredScreen(link = null) }

        onNodeWithText(text = "update_required_reload").assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(expected = 1, actual = reloads)
    }

    /** Verifies that the button is hidden without a link. */
    @Test
    fun noButtonWithoutALink() = runUITest {
        setUI { UpdateRequiredScreen(link = null) }

        onNodeWithText(text = "update_required_description").assertIsDisplayed()
        onNodeWithTag(testTag = "update_required_button").assertDoesNotExist()
    }
}
