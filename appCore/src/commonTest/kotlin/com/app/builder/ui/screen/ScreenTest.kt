package com.app.builder.ui.screen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.app.builder.test.TestCase
import com.app.builder.ui.core.container.LocalFloatingActionButtonPadding
import com.app.builder.ui.core.text.Text

class ScreenTest: TestCase() {

    /** Verifies that a default [ScaffoldState] provides a snackbar host. */
    @Test
    fun scaffoldState() = runUnitTest {
        val state = ScaffoldState()
        assertNotNull(actual = state.snackbarHost)
    }

    /** Verifies that [ScaffoldState] retains the provided top bar and bottom bar. */
    @Test
    fun scaffoldStateWithBars() = runUnitTest {
        val state = ScaffoldState(
            topBar = {},
            bottomBar = {},
        )
        assertNotNull(actual = state.topBar)
        assertNotNull(actual = state.bottomBar)
    }

    /** Verifies that [Screen] displays the top bar, bottom bar and content. */
    @Test
    fun screenWithTopBar() = runUITest {
        setUI {
            Screen(
                topBar = { Text(text = "Top Bar") },
                bottomBar = { Text(text = "Bottom Bar") },
            ) { Text(text = "Content") }
        }
        waitForIdle()

        onNodeWithText(text = "Top Bar").assertIsDisplayed()
        onNodeWithText(text = "Bottom Bar").assertIsDisplayed()
        onNodeWithText(text = "Content").assertIsDisplayed()
    }

    /** Verifies that [Screen] provides its scaffold state through [LocalScaffold]. */
    @Test
    fun screenWithLocalScaffold() = runUITest {
        var scaffoldState: ScaffoldState? = null

        setUI(
            compositionValues = listOf(
                LocalScaffold provides { state -> scaffoldState = state }
            )
        ) {
            Screen(topBar = {}) {}
        }

        waitForIdle()
        assertNotNull(actual = scaffoldState)
    }

    /** Verifies that [Screen] displays its floating action button at the bottom end of its content. */
    @Test
    fun screenWithFloatingActionButton() = runUITest {
        setUI {
            Screen(floatingActionButton = { Text(modifier = Modifier.testTag(tag = "fab"), text = "Fab") }) {
                Box(modifier = Modifier.testTag(tag = "content").fillMaxSize())
            }
        }
        waitForIdle()

        val content = onNodeWithTag(testTag = "content").fetchSemanticsNode().boundsInRoot
        val fab = onNodeWithTag(testTag = "fab").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(actual = fab.left > content.center.x && fab.top > content.center.y, message = "The floating action button is not at the bottom end: $fab in $content")
    }

    /** Verifies that [Screen] keeps its floating action button at the bottom end of its own content while a parent manages the Scaffold. */
    @Test
    fun screenWithFloatingActionButtonAndLocalScaffold() = runUITest {
        setUI(
            compositionValues = listOf(
                LocalScaffold provides {}
            )
        ) {
            Screen(floatingActionButton = { Text(modifier = Modifier.testTag(tag = "fab"), text = "Fab") }) {
                Box(modifier = Modifier.testTag(tag = "content").fillMaxSize())
            }
        }
        waitForIdle()

        val content = onNodeWithTag(testTag = "content").fetchSemanticsNode().boundsInRoot
        val fab = onNodeWithTag(testTag = "fab").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(actual = fab.left > content.center.x && fab.top > content.center.y, message = "The floating action button is not at the bottom end: $fab in $content")
    }

    /** Verifies that [Screen] provides a bottom padding through [LocalFloatingActionButtonPadding] only when it has a floating action button. */
    @Test
    fun screenWithFloatingActionButtonPadding() = runUITest {
        var withButton: PaddingValues? = null
        var withoutButton: PaddingValues? = null
        setUI {
            Screen(floatingActionButton = { Text(text = "Fab") }) { withButton = LocalFloatingActionButtonPadding.current }
            Screen { withoutButton = LocalFloatingActionButtonPadding.current }
        }
        waitForIdle()

        assertEquals(expected = 88.dp, actual = withButton?.calculateBottomPadding())
        assertEquals(expected = 0.dp, actual = withoutButton?.calculateBottomPadding())
    }

    /** Verifies that [Screen] provides a bottom padding through [LocalFloatingActionButtonPadding] while a parent manages the Scaffold. */
    @Test
    fun screenWithFloatingActionButtonPaddingAndLocalScaffold() = runUITest {
        var withButton: PaddingValues? = null
        var withoutButton: PaddingValues? = null
        setUI(
            compositionValues = listOf(
                LocalScaffold provides {}
            )
        ) {
            Screen(floatingActionButton = { Text(text = "Fab") }) { withButton = LocalFloatingActionButtonPadding.current }
            Screen { withoutButton = LocalFloatingActionButtonPadding.current }
        }
        waitForIdle()

        assertEquals(expected = 88.dp, actual = withButton?.calculateBottomPadding())
        assertEquals(expected = 0.dp, actual = withoutButton?.calculateBottomPadding())
    }

    /** Verifies that [Screen] does not invoke the back click callback until it is triggered. */
    @Test
    fun screenWithBackClick() = runUITest {
        var backClicked = false
        setUI {
            Screen(onBackClick = { backClicked = true }) {}
        }
        waitForIdle()
        assertTrue(actual = !backClicked)
    }

    /** Verifies that [Screen] renders the provided snackbar host. */
    @Test
    fun screenRendersSnackbarHost() = runUITest {
        setUI {
            Screen(snackbarHost = { Text(text = "Snackbar") }) {}
        }
        waitForIdle()

        onNodeWithText(text = "Snackbar").assertIsDisplayed()
    }
}
