package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.SequenceGame

/** The number of cells of the grid. */
private const val CELLS = 9

/** The longest a sequence can take to be shown, from the round starting until cells can be clicked. */
private const val MAX_SHOW_MILLIS = 10_000L

/** The time between two looks at the grid while a sequence is shown. */
private const val LOOK_MILLIS = 50L

class SequenceGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given, with the cells disabled. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { SequenceGame(best = 6) }

        onNodeWithText(text = "game_best: 6").assertExists()
        onNodeWithText(text = "game_sequence_hint").assertExists()
        onNodeWithTag(testTag = "sequence_cell_0").assertIsNotEnabled()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that a round shows a sequence of one cell and then lets the cells be clicked. */
    @Test
    fun roundShowsASequenceOfOneCell() = runUITest {
        mainClock.autoAdvance = false
        setUI { SequenceGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        val sequence = watchSequence()

        assertEquals(expected = 1, actual = sequence.size)
        onNodeWithTag(testTag = "sequence_cell_0").assertIsEnabled()
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that each sequence repeated scores a point and is shown again one cell longer. */
    @Test
    fun repeatingTheSequenceScores() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { SequenceGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        val first = watchSequence()
        clickCells(cells = first)

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")
        val second = watchSequence()
        assertEquals(expected = 2, actual = second.size)
        assertEquals(expected = first, actual = second.take(n = 1))
        clickCells(cells = second)

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 2")
        assertEquals(expected = emptyList(), actual = scores)
    }

    /** Verifies that a wrong cell ends the round, reporting the sequences repeated before it. */
    @Test
    fun wrongCellEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { SequenceGame(best = 0, onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        clickCells(cells = watchSequence())
        val next = watchSequence()
        clickCells(cells = next.take(n = 1) + (next[1] + 1) % CELLS)

        assertEquals(expected = listOf(1), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 1").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithTag(testTag = "sequence_cell_0").assertIsNotEnabled()
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { SequenceGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_sequence_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /**
     * Advances the clock while the game shows its sequence, noting each cell as it lights up, until the cells can be clicked. The first look comes after the highlight of the last click has gone and before the first cell lights up.
     *
     * @return The cells lit, in order.
     */
    private fun ComposeUiTest.watchSequence(): List<Int> {
        mainClock.advanceTimeBy(milliseconds = 550L)
        val sequence = mutableListOf<Int>()
        var previous: Int? = null
        var waited = 0L
        while (!cellsEnabled() && waited < MAX_SHOW_MILLIS) {
            val current = litCell()
            if (current != null && previous == null) sequence.add(element = current)
            previous = current
            mainClock.advanceTimeBy(milliseconds = LOOK_MILLIS)
            waited += LOOK_MILLIS
        }
        return sequence
    }

    /**
     * Clicks the given cells in order.
     *
     * @param cells The indexes of the cells to click.
     */
    private fun ComposeUiTest.clickCells(cells: List<Int>) {
        cells.forEach { cell ->
            onNodeWithTag(testTag = "sequence_cell_$cell").performClick()
            mainClock.advanceTimeByFrame()
        }
    }

    /**
     * Checks whether the cells can be clicked.
     *
     * @return `true` if the first cell is enabled.
     */
    private fun ComposeUiTest.cellsEnabled(): Boolean =
        SemanticsProperties.Disabled !in onNodeWithTag(testTag = "sequence_cell_0").fetchSemanticsNode().config

    /**
     * Finds the lit cell by its layout, a selected card carrying a border modifier the other cards lack.
     *
     * @return The index of the lit cell, or `null` when every cell looks the same.
     */
    private fun ComposeUiTest.litCell(): Int? {
        val counts = (0 until CELLS).map { cell ->
            onNodeWithTag(testTag = "sequence_cell_$cell").fetchSemanticsNode().layoutInfo.getModifierInfo().size
        }
        val common = counts.groupingBy { it }.eachCount().maxBy { it.value }.key
        return counts.indices.singleOrNull { counts[it] > common }
    }
}
