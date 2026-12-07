package com.app.builder.ui.component.game

import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import androidx.compose.foundation.background
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.LocalShapes

/** The number of cells on each row of the board. */
private const val COLUMNS = 6

/** The number of rows of the board. */
private const val ROWS = 8

/** The time a shift takes to fall a row while the score is zero. */
private const val FALL_MILLIS = 500L

/** The most clock steps a round is played for before giving up. */
private const val MAX_STEPS = 300

/** The most rounds played while trying to clear a row. */
private const val MAX_ROUNDS = 5

/** What a cell of the board shows. */
private enum class CellState { EMPTY, FALLING, COVERED }

/**
 * The falling shift as read from the board.
 *
 * @property row The row the shift is on.
 * @property column The column of the shift's first cell.
 * @property length The number of cells the shift covers.
 */
private data class SeenShift(val row: Int, val column: Int, val length: Int)

class ShiftPlannerGameTest: TestCase() {

    /** The color scheme the game is drawn with. */
    private lateinit var colors: ColorScheme

    /** The shapes the game is drawn with. */
    private lateinit var shapes: Shapes

    /** Verifies that the game waits to be started, showing the best score given and an empty board. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setGame(best = 8)

        onNodeWithText(text = "game_best: 8").assertExists()
        onNodeWithText(text = "game_shift_planner_hint").assertExists()
        onNodeWithTag(testTag = "shift_planner_cell_0").assertIsNotEnabled()
        assertTrue(actual = readBoard().all { it == CellState.EMPTY })
    }

    /** Verifies that a round puts a shift of one to three cells on the top row, which falls a row at a time. */
    @Test
    fun shiftFallsARowAtATime() = runUITest {
        setGame()

        startRound()
        val shift = assertNotNull(actual = fallingShift())
        assertEquals(expected = 0, actual = shift.row)
        assertTrue(actual = shift.length in 1..3)
        onNodeWithTag(testTag = "game_start").assertIsNotEnabled()

        mainClock.advanceTimeBy(milliseconds = FALL_MILLIS)

        assertEquals(expected = shift.copy(row = 1), actual = fallingShift())
    }

    /** Verifies that clicking a column moves the falling shift there, keeping it on the board. */
    @Test
    fun clickingAColumnMovesTheShift() = runUITest {
        setGame()

        startRound()
        val shift = assertNotNull(actual = fallingShift())
        val target = if (shift.column == 0) COLUMNS - 1 else 0
        clickColumn(column = target)

        assertEquals(expected = shift.copy(column = min(a = target, b = COLUMNS - shift.length)), actual = fallingShift())
    }

    /** Verifies that the round ends when a new shift has no room at the top, reporting the score. */
    @Test
    fun roundEndsWhenTheBoardIsFull() = runUITest {
        val scores = mutableListOf<Int>()
        setGame(onScore = { scores.add(element = it) })

        startRound()
        playUntilOver { clickColumn(column = 0) }

        assertEquals(expected = listOf(score()), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: ${score()}").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        assertTrue(actual = readBoard().none { it == CellState.FALLING })
    }

    /** Verifies that covering every cell of a row clears it and scores a point. */
    @Test
    fun fullRowClearsAndScores() = runUITest {
        setGame()

        var rounds = 0
        while (score() == 0 && rounds < MAX_ROUNDS) {
            rounds++
            startRound()
            playUntilOver(done = { score() > 0 }) { fillBottomRow() }
        }

        assertTrue(actual = score() > 0)
    }

    /**
     * Renders the game with the test clock held still, keeping its color scheme and shapes.
     *
     * @param best The best score so far.
     * @param onScore Callback invoked with the score of a round when it ends.
     */
    private fun ComposeUiTest.setGame(best: Int = 0, onScore: (Int) -> Unit = {}) {
        mainClock.autoAdvance = false
        setUI {
            colors = LocalColorScheme.current
            shapes = LocalShapes.current
            ShiftPlannerGame(best = best, onScore = onScore)
        }
    }

    /** Clicks the start button and lets the first shift appear. */
    private fun ComposeUiTest.startRound() {
        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
    }

    /**
     * Advances the clock a fall at a time until the round ends, acting before each fall.
     *
     * @param done Checks whether to stop before the round ends.
     * @param step The action to take before each fall.
     */
    private fun ComposeUiTest.playUntilOver(done: () -> Boolean = { false }, step: ComposeUiTest.() -> Unit) {
        var steps = 0
        while (SemanticsProperties.Disabled in onNodeWithTag(testTag = "game_start").fetchSemanticsNode().config && !done() && steps < MAX_STEPS) {
            step()
            mainClock.advanceTimeBy(milliseconds = FALL_MILLIS)
            steps++
        }
    }

    /** Steers the falling shift to fill the bottom row from the left, parking any shift too long for the gap over the cells already covered. */
    private fun ComposeUiTest.fillBottomRow() {
        val board = readBoard()
        val shift = fallingShift(board = board) ?: return
        val filled = (0 until COLUMNS).takeWhile { board[(ROWS - 1) * COLUMNS + it] == CellState.COVERED }.count()
        clickColumn(column = if (shift.length <= COLUMNS - filled) filled else 0)
    }

    /**
     * Clicks a column of the board and lets the board redraw, waiting for idle first so that the click's state change is seen by the next frame.
     *
     * @param column The column to click.
     */
    private fun ComposeUiTest.clickColumn(column: Int) {
        onNodeWithTag(testTag = "shift_planner_cell_${ROWS / 2 * COLUMNS + column}").performClick()
        waitForIdle()
        mainClock.advanceTimeByFrame()
    }

    /**
     * Finds the falling shift on the board.
     *
     * @param board The state of every cell.
     * @return The falling shift, or `null` when no shift is falling.
     */
    private fun ComposeUiTest.fallingShift(board: List<CellState> = readBoard()): SeenShift? {
        val cells = board.indices.filter { board[it] == CellState.FALLING }
        if (cells.isEmpty()) return null
        return SeenShift(row = cells.first() / COLUMNS, column = cells.first() % COLUMNS, length = cells.size)
    }

    /**
     * Reads the state of every cell from the background modifier of its layout.
     *
     * @return The state of each cell, by index.
     */
    private fun ComposeUiTest.readBoard(): List<CellState> {
        val falling = Modifier.background(color = colors.tertiary, shape = shapes.extraSmall)
        val covered = Modifier.background(color = colors.primary, shape = shapes.extraSmall)
        return (0 until ROWS * COLUMNS).map { cell ->
            val modifiers = onNodeWithTag(testTag = "shift_planner_cell_$cell").fetchSemanticsNode().layoutInfo.getModifierInfo().map { it.modifier }
            when {
                falling in modifiers -> CellState.FALLING
                covered in modifiers -> CellState.COVERED
                else -> CellState.EMPTY
            }
        }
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
