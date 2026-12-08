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
import androidx.compose.ui.test.performTouchInput
import com.app.builder.test.TestCase

class PipePressureGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { PipePressureGame(best = 31) }

        onNodeWithText(text = "game_best: 31").assertExists()
        onNodeWithText(text = "game_pipe_pressure_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that a round is being played right after it starts, the needle still inside the zone. */
    @Test
    fun roundIsPlayedWhileTheNeedleIsInTheZone() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { PipePressureGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 200L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertIsNotEnabled()
    }

    /** Verifies that the pressure builds when the board is left alone until the needle leaves the zone, ending the round after more than a second. */
    @Test
    fun pressureBuildsUntilTheRoundEnds() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { PipePressureGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 5000L)

        assertEquals(expected = listOf(score()), actual = scores)
        assertTrue(actual = score() >= 1, message = "Score ${score()}")
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: ${score()}").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that holding the board releases the pressure, which takes the needle out of the zone sooner than leaving the board alone does. */
    @Test
    fun holdingReleasesThePressure() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { PipePressureGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "pipe_pressure_board").performTouchInput { down(position = center) }
        mainClock.advanceTimeBy(milliseconds = 1000L)

        assertEquals(expected = listOf(0), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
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
