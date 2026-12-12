package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.app.builder.test.TestCase
import com.app.builder.ui.game.TagCatcherGame

/** The longest a round is played for before giving up. */
private const val MAX_ROUND_MILLIS = 60_000L

/** The time between two looks at the game while a round is played. */
private const val STEP_MILLIS = 500L

class TagCatcherGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { TagCatcherGame(best = 11) }

        onNodeWithText(text = "game_best: 11").assertExists()
        onNodeWithText(text = "game_tag_catcher_hint").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that tags falling on a board narrow enough for the phone to reach every one are all caught, each scoring a point. */
    @Test
    fun phoneCatchesTagsWithinReach() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { TagCatcherGame(modifier = Modifier.width(width = 60.dp), onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 10_000L)

        assertTrue(actual = score() > 0)
        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that the round ends on the third tag missed, reporting the score, on a board too wide for the phone to reach most tags. */
    @Test
    fun roundEndsOnTheThirdMiss() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { TagCatcherGame(modifier = Modifier.requiredWidth(width = 2000.dp), onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "tag_catcher_board").performTouchInput { click(position = center) }
        var waited = 0L
        while (onAllNodesWithTag(testTag = "game_stop").fetchSemanticsNodes().isNotEmpty() && waited < MAX_ROUND_MILLIS) {
            mainClock.advanceTimeBy(milliseconds = STEP_MILLIS)
            waited += STEP_MILLIS
        }

        assertEquals(expected = listOf(score()), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: ${score()}").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { TagCatcherGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_tag_catcher_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /**
     * Reads the score shown in the status line.
     *
     * @return The score.
     */
    private fun ComposeUiTest.score(): Int =
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text]
            .single().text.substringAfter(delimiter = ": ").toInt()
}
