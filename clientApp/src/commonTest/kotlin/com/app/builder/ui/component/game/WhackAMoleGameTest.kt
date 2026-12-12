package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.WhackAMoleGame

/** The number of cells of the grid. */
private const val CELLS = 9

class WhackAMoleGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given and the full round time, with the cells disabled. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { WhackAMoleGame(best = 21) }

        onNodeWithText(text = "game_best: 21").assertExists()
        onNodeWithText(text = "game_time: 30").assertExists()
        onNodeWithText(text = "game_whack_a_mole_hint").assertExists()
        onNodeWithTag(testTag = "whack_a_mole_cell_0").assertIsNotEnabled()
    }

    /** Verifies that a round starts after a countdown from three, hiding the grid meanwhile. */
    @Test
    fun roundStartsAfterACountdown() = runUITest {
        mainClock.autoAdvance = false
        setUI { WhackAMoleGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 500L)

        listOf("3", "2", "1").forEach { count ->
            onNodeWithTag(testTag = "game_countdown").assertTextEquals(count)
            onNodeWithTag(testTag = "whack_a_mole_cell_0").assertDoesNotExist()
            mainClock.advanceTimeBy(milliseconds = 1000L)
        }

        onNodeWithTag(testTag = "game_countdown").assertDoesNotExist()
        onNodeWithTag(testTag = "whack_a_mole_cell_0").assertIsEnabled()
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that only the broken cell scores, once, and that the next cell to break scores again. */
    @Test
    fun fixingTheBrokenCellScores() = runUITest {
        mainClock.autoAdvance = false
        setUI { WhackAMoleGame() }

        startRound()
        clickEveryCell()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")

        mainClock.advanceTimeBy(milliseconds = 1000L)
        clickEveryCell()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 2")
    }

    /** Verifies that the round ends after thirty seconds, reporting the cells fixed. */
    @Test
    fun roundEndsWhenTimeRunsOut() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { WhackAMoleGame(onScore = { scores.add(element = it) }) }

        startRound()
        clickEveryCell()
        mainClock.advanceTimeBy(milliseconds = 31_000L)

        assertEquals(expected = listOf(1), actual = scores)
        onNodeWithText(text = "game_time: 0").assertExists()
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 1").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithTag(testTag = "whack_a_mole_cell_0").assertIsNotEnabled()
    }

    /** Verifies that the stop button abandons a countdown and a round being played without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { WhackAMoleGame(onScore = { scores.add(element = it) }) }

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
        onNodeWithText(text = "game_whack_a_mole_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /** Clicks the start button and advances the clock past the countdown and the first cell breaking. */
    private fun ComposeUiTest.startRound() {
        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 3100L)
    }

    /** Clicks every cell of the grid once, the clock held still. */
    private fun ComposeUiTest.clickEveryCell() {
        (0 until CELLS).forEach { cell ->
            onNodeWithTag(testTag = "whack_a_mole_cell_$cell").performClick()
            mainClock.advanceTimeByFrame()
        }
    }
}
