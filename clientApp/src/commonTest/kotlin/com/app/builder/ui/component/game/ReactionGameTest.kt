package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.ReactionGame

/** The longest wait before the alarm goes off, with a margin. */
private const val MAX_WAIT_MILLIS = 4100L

class ReactionGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given, with the alarm disabled. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { ReactionGame(best = 850) }

        onNodeWithText(text = "game_best: 850").assertExists()
        onNodeWithText(text = "game_reaction_hint").assertExists()
        onNodeWithTag(testTag = "reaction_alarm").assertIsNotEnabled()
    }

    /** Verifies that a click before the alarm goes off ends the round without points. */
    @Test
    fun clickBeforeTheAlarmScoresNothing() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { ReactionGame(best = 300, onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "game_stop").assertExists()
        onNodeWithTag(testTag = "reaction_alarm").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = listOf(0), actual = scores)
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
        onNodeWithText(text = "game_best: 300").assertExists()
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that a click after the alarm goes off ends the round with up to a thousand points. */
    @Test
    fun clickAfterTheAlarmScores() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { ReactionGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = MAX_WAIT_MILLIS)
        onNodeWithTag(testTag = "reaction_alarm").performClick()
        mainClock.advanceTimeByFrame()

        val score = score()
        assertTrue(actual = score in 1..1000, message = score.toString())
        assertEquals(expected = listOf(score), actual = scores)
        onNodeWithText(text = "game_best: $score").assertExists()
        onNodeWithTag(testTag = "reaction_alarm").assertIsNotEnabled()
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { ReactionGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_reaction_hint").assertExists()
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
