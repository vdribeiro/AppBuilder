package com.app.builder.ui.game

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase

class GameStatusTest: TestCase() {

    /** Verifies that the status line shows the score and the best score, and no time when none is given. */
    @Test
    fun statusShowsScoreAndBest() = runUITest {
        setUI { GameStatus(score = 12, best = 30) }

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 12")
        onNodeWithText(text = "game_best: 30").assertExists()
        onNodeWithText(text = "game_time", substring = true).assertDoesNotExist()
    }

    /** Verifies that the status line shows the time left when one is given. */
    @Test
    fun statusShowsTime() = runUITest {
        setUI { GameStatus(score = 0, best = 5, time = "7.5") }

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
        onNodeWithText(text = "game_time: 7.5").assertExists()
        onNodeWithText(text = "game_best: 5").assertExists()
    }

    /** Verifies that the footer of a game waiting to be started shows the hint and a start button that starts a round. */
    @Test
    fun startShowsHintAndStarts() = runUITest {
        var starts = 0
        var stops = 0
        setUI { GameStart(hint = "game_reaction_hint", over = false, onStart = { starts++ }, onStop = { stops++ }) }

        onNodeWithText(text = "game_reaction_hint").assertExists()
        onNodeWithText(text = "game_over").assertDoesNotExist()
        onNodeWithTag(testTag = "game_stop").assertDoesNotExist()
        onNodeWithTag(testTag = "game_start").assertTextEquals("game_start").performClick()

        assertEquals(expected = 1, actual = starts)
        assertEquals(expected = 0, actual = stops)
    }

    /** Verifies that the footer of a game whose round has ended shows that the game is over in place of the hint, and a play again button that starts a round. */
    @Test
    fun startShowsGameOverAndStartsAgain() = runUITest {
        var starts = 0
        var stops = 0
        setUI { GameStart(hint = "game_reaction_hint", over = true, onStart = { starts++ }, onStop = { stops++ }) }

        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_reaction_hint").assertDoesNotExist()
        onNodeWithTag(testTag = "game_start").assertTextEquals("game_again").performClick()

        assertEquals(expected = 1, actual = starts)
        assertEquals(expected = 0, actual = stops)
    }

    /** Verifies that the footer of a game being played shows the hint and a stop button that stops the round. */
    @Test
    fun startShowsStopWhilePlaying() = runUITest {
        var starts = 0
        var stops = 0
        setUI { GameStart(hint = "game_reaction_hint", over = false, playing = true, onStart = { starts++ }, onStop = { stops++ }) }

        onNodeWithText(text = "game_reaction_hint").assertExists()
        onNodeWithTag(testTag = "game_start").assertDoesNotExist()
        onNodeWithTag(testTag = "game_stop").assertTextEquals("game_stop").performClick()

        assertEquals(expected = 0, actual = starts)
        assertEquals(expected = 1, actual = stops)
    }

    /** Verifies that the button follows the round, stopping while one is played and starting once it has ended. */
    @Test
    fun startFollowsPlaying() = runUITest {
        val clicks = mutableListOf<String>()
        var playing by mutableStateOf(value = true)
        setUI { GameStart(hint = "game_reaction_hint", over = true, playing = playing, onStart = { clicks.add(element = "start") }, onStop = { clicks.add(element = "stop") }) }

        onNodeWithText(text = "game_over").assertExists()
        onNodeWithTag(testTag = "game_stop").assertTextEquals("game_stop").performClick()
        playing = false
        waitForIdle()
        onNodeWithTag(testTag = "game_stop").assertDoesNotExist()
        onNodeWithTag(testTag = "game_start").assertTextEquals("game_again").performClick()

        assertEquals(expected = listOf("stop", "start"), actual = clicks)
    }

    /** Verifies that the countdown starts at three. */
    @Test
    fun countdownStartsAtThree() = runUnitTest {
        assertEquals(expected = 3, actual = COUNTDOWN_START)
    }

    /** Verifies that the countdown shows its number and counts it down a second at a time, ending with no number. */
    @Test
    fun countdownCountsDown() = runUITest {
        val counts = mutableListOf<Int?>()
        var count by mutableStateOf<Int?>(value = COUNTDOWN_START)
        mainClock.autoAdvance = false
        setUI {
            GameCountdown(
                count = count,
                onCount = { next ->
                    counts.add(element = next)
                    count = next
                }
            )
        }
        mainClock.advanceTimeBy(milliseconds = 500L)

        listOf("3", "2", "1").forEach { number ->
            onNodeWithTag(testTag = "game_countdown").assertTextEquals(number)
            mainClock.advanceTimeBy(milliseconds = 1000L)
        }

        onNodeWithTag(testTag = "game_countdown").assertDoesNotExist()
        assertEquals(expected = listOf(2, 1, null), actual = counts)
    }

    /** Verifies that without a number the countdown shows nothing and never counts. */
    @Test
    fun countdownWithoutNumber() = runUITest {
        val counts = mutableListOf<Int?>()
        mainClock.autoAdvance = false
        setUI { GameCountdown(count = null, onCount = { counts.add(element = it) }) }

        mainClock.advanceTimeBy(milliseconds = 5000L)

        onNodeWithTag(testTag = "game_countdown").assertDoesNotExist()
        assertEquals(expected = emptyList(), actual = counts)
    }
}
