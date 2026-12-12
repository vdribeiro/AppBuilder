package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.SlidingTilesGame

/** The number of cells on each side of the board. */
private const val SIDE = 3

/** The tiles in order, the empty cell last as `0`. */
private val solvedTiles = (1 until SIDE * SIDE) + 0

class SlidingTilesGameTest: TestCase() {

    /** Verifies that the board shows the tiles in order and ignores clicks until a round is started. */
    @Test
    fun boardIsInOrderBeforeStarting() = runUITest {
        setUI { SlidingTilesGame(best = 250) }

        assertEquals(expected = solvedTiles, actual = readTiles())
        onNodeWithText(text = "game_best: 250").assertExists()
        onNodeWithText(text = "game_sliding_tiles_hint").assertExists()

        onNodeWithTag(testTag = "sliding_tiles_cell_7").performClick()

        assertEquals(expected = solvedTiles, actual = readTiles())
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /** Verifies that starting a round shuffles the tiles and disables the start button. */
    @Test
    fun startingShufflesTheTiles() = runUITest {
        setUI { SlidingTilesGame() }

        onNodeWithTag(testTag = "game_start").performClick()

        val tiles = readTiles()
        assertNotEquals(illegal = solvedTiles, actual = tiles)
        assertEquals(expected = solvedTiles.sorted(), actual = tiles.sorted())
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 300")
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that a tile next to the empty cell slides into it and costs a point, while any other tile stays put. */
    @Test
    fun onlyTilesNextToTheEmptyCellSlide() = runUITest {
        setUI { SlidingTilesGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        val tiles = readTiles()
        val empty = tiles.indexOf(element = 0)
        val far = tiles.indices.first { it != empty && !adjacent(one = it, other = empty) }
        val near = tiles.indices.first { adjacent(one = it, other = empty) }

        onNodeWithTag(testTag = "sliding_tiles_cell_$far").performClick()
        assertEquals(expected = tiles, actual = readTiles())
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 300")

        onNodeWithTag(testTag = "sliding_tiles_cell_$near").performClick()
        assertEquals(expected = tiles.slide(cell = near), actual = readTiles())
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 299")
    }

    /** Verifies that putting the tiles in order ends the round, reporting three hundred points less one for each move. */
    @Test
    fun solvingTheBoardEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        setUI { SlidingTilesGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        val moves = solve(tiles = readTiles())
        moves.forEach { onNodeWithTag(testTag = "sliding_tiles_cell_$it").performClick() }

        val score = 300 - moves.size
        assertEquals(expected = solvedTiles, actual = readTiles())
        assertEquals(expected = listOf(score), actual = scores)
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: $score")
        onNodeWithText(text = "game_best: $score").assertExists()
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { SlidingTilesGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_sliding_tiles_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /**
     * Reads the number shown on each cell of the board.
     *
     * @return The tiles by cell, the empty cell as `0`.
     */
    private fun ComposeUiTest.readTiles(): List<Int> = (0 until SIDE * SIDE).map { cell ->
        onNodeWithTag(testTag = "sliding_tiles_cell_$cell").fetchSemanticsNode().config
            .getOrNull(key = SemanticsProperties.Text)?.firstOrNull()?.text?.toInt() ?: 0
    }

    /**
     * Checks whether two cells of the board share a side.
     *
     * @param one A cell's index.
     * @param other Another cell's index.
     * @return `true` if the cells are next to each other on a row or a column.
     */
    private fun adjacent(one: Int, other: Int): Boolean =
        abs(n = one / SIDE - other / SIDE) + abs(n = one % SIDE - other % SIDE) == 1

    /**
     * Moves the tile of a cell into the empty cell.
     *
     * @param cell The index of the cell holding the tile.
     * @return The tiles after the move.
     */
    private fun List<Int>.slide(cell: Int): List<Int> = toMutableList().also {
        it[indexOf(element = 0)] = this[cell]
        it[cell] = 0
    }

    /**
     * Finds the shortest list of clicks putting the tiles in order, by a breadth-first search over the boards.
     *
     * @param tiles The tiles by cell, the empty cell as `0`.
     * @return The cells to click, in order.
     */
    private fun solve(tiles: List<Int>): List<Int> {
        val previous = mutableMapOf<List<Int>, Pair<List<Int>, Int>?>(tiles to null)
        val pending = ArrayDeque(elements = listOf(tiles))
        while (solvedTiles !in previous) {
            val board = pending.removeFirst()
            val empty = board.indexOf(element = 0)
            board.indices.filter { adjacent(one = it, other = empty) }.forEach { cell ->
                val next = board.slide(cell = cell)
                if (next !in previous) {
                    previous[next] = board to cell
                    pending.addLast(element = next)
                }
            }
        }
        return generateSequence(seed = solvedTiles) { previous[it]?.first }
            .mapNotNull { previous[it]?.second }
            .toList()
            .reversed()
    }
}
