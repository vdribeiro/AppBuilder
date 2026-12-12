package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.OnTimePunchGame

/** The time the hand takes to sweep from the top of the clock to the first mark, a quarter turn at the starting speed. */
private const val FIRST_MARK_MILLIS = 600L

class OnTimePunchGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { OnTimePunchGame(best = 12) }

        onNodeWithText(text = "game_best: 12").assertExists()
        onNodeWithText(text = "game_on_time_punch_hint").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that a click while the hand is on the mark scores a point and keeps the round going. */
    @Test
    fun clickOnTheMarkScores() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { OnTimePunchGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = FIRST_MARK_MILLIS)
        onNodeWithTag(testTag = "on_time_punch_clock").performClick()
        mainClock.advanceTimeByFrame()

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")
        onNodeWithTag(testTag = "game_stop").assertExists()
        assertEquals(expected = emptyList(), actual = scores)
    }

    /** Verifies that a click off the mark ends the round, reporting the marks hit before it. */
    @Test
    fun clickOffTheMarkEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { OnTimePunchGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = FIRST_MARK_MILLIS)
        onNodeWithTag(testTag = "on_time_punch_clock").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "on_time_punch_clock").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = listOf(1), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 1").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that a click before the hand reaches the first mark ends the round without points, and that starting again resets it. */
    @Test
    fun earlyClickEndsTheRoundWithoutPoints() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { OnTimePunchGame(best = 4, onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "on_time_punch_clock").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = listOf(0), actual = scores)
        onNodeWithText(text = "game_best: 4").assertExists()

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "game_stop").assertExists()
        onNodeWithText(text = "game_on_time_punch_hint").assertExists()
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { OnTimePunchGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_on_time_punch_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }
}
