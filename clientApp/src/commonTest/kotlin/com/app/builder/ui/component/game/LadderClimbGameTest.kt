package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase

class LadderClimbGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given and ignoring the sides. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { LadderClimbGame(best = 23) }

        onNodeWithText(text = "game_best: 23").assertExists()
        onNodeWithText(text = "game_ladder_climb_hint").assertExists()
        onNodeWithTag(testTag = "ladder_climb_left").assertIsNotEnabled()
        onNodeWithTag(testTag = "ladder_climb_right").assertIsNotEnabled()
    }

    /** Verifies that clicking the side of the next rung scores a point each time and keeps the round going. */
    @Test
    fun sideOfTheNextRungScores() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { LadderClimbGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        repeat(times = 5) {
            onNodeWithTag(testTag = "ladder_climb_${nextSide()}").performClick()
            mainClock.advanceTimeByFrame()
        }

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 5")
        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertIsNotEnabled()
    }

    /** Verifies that clicking the other side ends the round, reporting the rungs climbed before it. */
    @Test
    fun otherSideEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { LadderClimbGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "ladder_climb_${nextSide()}").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "ladder_climb_${if (nextSide() == "left") "right" else "left"}").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = listOf(1), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 1").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithTag(testTag = "ladder_climb_left").assertIsNotEnabled()
    }

    /** Verifies that the round ends when its time runs out without a rung being climbed. */
    @Test
    fun roundEndsWhenTimeRunsOut() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { LadderClimbGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 5000L)
        assertEquals(expected = emptyList(), actual = scores)

        mainClock.advanceTimeBy(milliseconds = 3000L)

        assertEquals(expected = listOf(0), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /**
     * Reads the side of the next rung to climb.
     *
     * @return `"left"` or `"right"`.
     */
    private fun ComposeUiTest.nextSide(): String =
        if (onAllNodesWithTag(testTag = "ladder_climb_rung_0_left").fetchSemanticsNodes().isNotEmpty()) "left" else "right"
}
