package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.StackerGame

/** The time the second block takes to slide from the left edge to the right one, where it misses the tower. */
private const val SLIDE_TO_EDGE_MILLIS = 1700L

class StackerGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { StackerGame(best = 5) }

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
        onNodeWithText(text = "game_best: 5").assertExists()
        onNodeWithText(text = "game_stacker_hint").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that a block dropped on the tower scores a point and a block missing it ends the round with that score. */
    @Test
    fun missingTheTowerEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { StackerGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "game_stop").assertExists()

        onNodeWithTag(testTag = "stacker_board").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")

        mainClock.advanceTimeBy(milliseconds = SLIDE_TO_EDGE_MILLIS)
        onNodeWithTag(testTag = "stacker_board").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = listOf(1), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 1").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithText(text = "game_again").assertExists()
    }

    /** Verifies that the block keeps sliding back and forth without ending the round until the board is clicked. */
    @Test
    fun blockSlidesUntilDropped() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { StackerGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 4000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that starting again after a round resets the score and keeps the best score shown. */
    @Test
    fun startingAgainResetsTheScore() = runUITest {
        mainClock.autoAdvance = false
        setUI { StackerGame(best = 3) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "stacker_board").performClick()
        mainClock.advanceTimeBy(milliseconds = SLIDE_TO_EDGE_MILLIS)
        onNodeWithTag(testTag = "stacker_board").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
        onNodeWithText(text = "game_best: 3").assertExists()
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { StackerGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_stacker_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }
}
