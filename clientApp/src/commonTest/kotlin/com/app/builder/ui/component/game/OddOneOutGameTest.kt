package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.app.builder.test.TestCase
import com.app.builder.ui.game.OddOneOutGame

/** The number of cells of the board. */
private const val CELLS = 16

class OddOneOutGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given and the full round time. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { OddOneOutGame(best = 9) }

        onNodeWithText(text = "game_best: 9").assertExists()
        onNodeWithText(text = "game_time: 30").assertExists()
        onNodeWithText(text = "game_odd_one_out_hint").assertExists()
        onNodeWithTag(testTag = "odd_one_out_cell_0").assertIsNotEnabled()
    }

    /** Verifies that a round starts after a countdown from three, hiding the board meanwhile. */
    @Test
    fun roundStartsAfterACountdown() = runUITest {
        mainClock.autoAdvance = false
        setUI { OddOneOutGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 500L)

        listOf("3", "2", "1").forEach { count ->
            onNodeWithTag(testTag = "game_countdown").assertTextEquals(count)
            onNodeWithTag(testTag = "odd_one_out_cell_0").assertDoesNotExist()
            onNodeWithTag(testTag = "game_stop").assertExists()
            mainClock.advanceTimeBy(milliseconds = 1000L)
        }

        onNodeWithTag(testTag = "game_countdown").assertDoesNotExist()
        onNodeWithTag(testTag = "odd_one_out_cell_0").assertIsEnabled()
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that clicking the odd cell scores a point while each other cell clicked before it takes two seconds off the round. */
    @Test
    fun oddCellScoresAndOthersCostTime() = runUITest {
        mainClock.autoAdvance = false
        setUI { OddOneOutGame() }

        startRound()
        val misses = clickUntilScored()

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")
        onNodeWithText(text = "game_time: ${30 - 2 * misses}").assertExists()
    }

    /** Verifies that the round ends when its time runs out, reporting the odd cells found and clearing the board. */
    @Test
    fun roundEndsWhenTimeRunsOut() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { OddOneOutGame(onScore = { scores.add(element = it) }) }

        startRound()
        clickUntilScored()
        mainClock.advanceTimeBy(milliseconds = 31_000L)

        assertEquals(expected = listOf(1), actual = scores)
        onNodeWithText(text = "game_time: 0").assertExists()
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 1").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithTag(testTag = "odd_one_out_cell_0").assertIsNotEnabled()
    }

    /** Verifies that the stop button abandons a countdown and a round being played without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { OddOneOutGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 500L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 5000L)

        onNodeWithTag(testTag = "game_countdown").assertDoesNotExist()
        onNodeWithTag(testTag = "game_start").assertExists()

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 3500L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_odd_one_out_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /** Clicks the start button and advances the clock past the countdown. */
    private fun ComposeUiTest.startRound() {
        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 3100L)
    }

    /**
     * Clicks the cells in order, through their click action so the clock only moves a frame per click, until one of them is the odd one and scores a point.
     *
     * @return The number of cells clicked before the odd one.
     */
    private fun ComposeUiTest.clickUntilScored(): Int {
        val misses = (0 until CELLS).indexOfFirst { cell ->
            onNodeWithTag(testTag = "odd_one_out_cell_$cell").performSemanticsAction(key = SemanticsActions.OnClick)
            mainClock.advanceTimeByFrame()
            score() == 1
        }
        assertTrue(actual = misses >= 0)
        return misses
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
