package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.PunchClickerGame

class PunchClickerGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given and the full round time, and ignores punches. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { PunchClickerGame(best = 40) }

        onNodeWithText(text = "game_best: 40").assertExists()
        onNodeWithText(text = "game_time: 10.0").assertExists()
        onNodeWithText(text = "game_punch_clicker_hint").assertExists()

        onNodeWithTag(testTag = "punch_clicker_button").performClick()

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /** Verifies that a round starts after a countdown from three, hiding the punch button meanwhile. */
    @Test
    fun roundStartsAfterACountdown() = runUITest {
        mainClock.autoAdvance = false
        setUI { PunchClickerGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 500L)

        listOf("3", "2", "1").forEach { count ->
            onNodeWithTag(testTag = "game_countdown").assertTextEquals(count)
            onNodeWithTag(testTag = "punch_clicker_button").assertDoesNotExist()
            onNodeWithTag(testTag = "game_stop").assertExists()
            mainClock.advanceTimeBy(milliseconds = 1000L)
        }

        onNodeWithTag(testTag = "game_countdown").assertDoesNotExist()
        onNodeWithTag(testTag = "punch_clicker_button").assertExists()
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that each punch during a round scores a point. */
    @Test
    fun punchesScore() = runUITest {
        mainClock.autoAdvance = false
        setUI { PunchClickerGame() }

        startRound()
        punch(times = 3)

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 3")
        onNodeWithText(text = "game_time: 10.0").assertDoesNotExist()
    }

    /** Verifies that the round ends after ten seconds, reporting the punches, and ignores punches after it. */
    @Test
    fun roundEndsAfterTenSeconds() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { PunchClickerGame(onScore = { scores.add(element = it) }) }

        startRound()
        punch(times = 5)
        mainClock.advanceTimeBy(milliseconds = 10_100L)

        assertEquals(expected = listOf(5), actual = scores)
        onNodeWithText(text = "game_time: 0.0").assertExists()
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 5").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()

        punch(times = 1)
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 5")
    }

    /** Verifies that the stop button abandons a countdown and a round being played without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { PunchClickerGame(onScore = { scores.add(element = it) }) }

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
        onNodeWithText(text = "game_punch_clicker_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /** Clicks the start button and advances the clock past the countdown. */
    private fun ComposeUiTest.startRound() {
        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 3100L)
    }

    /**
     * Clicks the punch button a number of times.
     *
     * @param times The number of clicks.
     */
    private fun ComposeUiTest.punch(times: Int) {
        repeat(times = times) {
            onNodeWithTag(testTag = "punch_clicker_button").performClick()
            mainClock.advanceTimeByFrame()
        }
    }
}
