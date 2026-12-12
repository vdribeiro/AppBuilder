package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.WireConnectGame

/** The number of cells on each side of the board. */
private const val SIDE = 4

/** The cell the cable starts at. */
private const val SOURCE = 0

/** The cell the cable has to reach. */
private const val SINK = SIDE * SIDE - 1

/** The open sides of a cell as bits, clockwise from the top: north, east, south and west. */
private val sides = listOf(1, 2, 4, 8)

/** How far in from a cell's edge its sides are looked at, as a fraction of the cell's size. */
private const val SIDE_INSET = 0.12f

class WireConnectGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given and the full round time, with the board disabled. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { WireConnectGame(best = 2) }

        onNodeWithText(text = "game_best: 2").assertExists()
        onNodeWithText(text = "game_time: 60").assertExists()
        onNodeWithText(text = "game_wire_connect_hint").assertExists()
        onNodeWithTag(testTag = "wire_connect_cell_0").assertIsNotEnabled()
    }

    /** Verifies that a round starts after a countdown and deals a board that can be clicked. */
    @Test
    fun roundDealsABoardAfterACountdown() = runUITest {
        mainClock.autoAdvance = false
        setUI { WireConnectGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 500L)
        onNodeWithTag(testTag = "game_countdown").assertTextEquals("3")
        onNodeWithTag(testTag = "wire_connect_cell_0").assertDoesNotExist()
        mainClock.advanceTimeBy(milliseconds = 3000L)

        onNodeWithTag(testTag = "game_countdown").assertDoesNotExist()
        onNodeWithTag(testTag = "game_stop").assertExists()
        onNodeWithTag(testTag = "wire_connect_cell_0").assertIsEnabled()
    }

    /** Verifies that the board dealt has a piece on every cell and its corners not yet joined, where the platform draws captured images. */
    @Test
    fun dealtBoardIsNotYetJoined() = runUITest {
        mainClock.autoAdvance = false
        setUI { WireConnectGame() }

        startRound()
        val wires = readWires() ?: error("board not read")

        assertTrue(actual = wires.all { it != 0 })
        assertFalse(actual = SINK in wires.powered())
    }

    /** Verifies that clicking a piece turns it a quarter clockwise, where the platform draws captured images. */
    @Test
    fun clickingAPieceTurnsIt() = runUITest {
        mainClock.autoAdvance = false
        setUI { WireConnectGame() }

        startRound()
        val wires = readWires() ?: error("board not read")
        val cell = wires.indices.first { cell -> SINK !in wires.mapIndexed { index, piece -> if (index == cell) piece.turned() else piece }.powered() }
        onNodeWithTag(testTag = "wire_connect_cell_$cell").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = wires.mapIndexed { index, piece -> if (index == cell) piece.turned() else piece }, actual = readWires())
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /** Verifies that joining both corners scores a point and deals a new board, where the platform draws captured images. */
    @Test
    fun joiningTheCornersScores() = runUITest {
        mainClock.autoAdvance = false
        setUI { WireConnectGame() }

        startRound()
        val wires = readWires() ?: error("board not read")
        connect(wires = wires)

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")
        assertFalse(actual = SINK in assertNotNull(actual = readWires()).powered())
    }

    /** Verifies that the round ends after sixty seconds, reporting the score and disabling the board. */
    @Test
    fun roundEndsWhenTimeRunsOut() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { WireConnectGame(onScore = { scores.add(element = it) }) }

        startRound()
        mainClock.advanceTimeBy(milliseconds = 61_000L)

        assertEquals(expected = listOf(0), actual = scores)
        onNodeWithText(text = "game_time: 0").assertExists()
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 0").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithTag(testTag = "wire_connect_cell_0").assertIsNotEnabled()
    }

    /** Verifies that the stop button abandons a countdown and a round being played without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { WireConnectGame(onScore = { scores.add(element = it) }) }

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
        onNodeWithText(text = "game_wire_connect_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /** Clicks the start button and advances the clock past the countdown. */
    private fun ComposeUiTest.startRound() {
        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 3100L)
    }

    /**
     * Finds a cable joining both corners of the board and turns its pieces until the score goes up.
     *
     * @param wires The open sides of each cell, as read from the board.
     */
    private fun ComposeUiTest.connect(wires: List<Int>) {
        val turns = assertNotNull(actual = route(wires = wires, path = listOf(SOURCE), entry = 0))
        val clicks = turns.flatMap { (cell, count) -> List(size = count) { cell } }
        for (cell in clicks) {
            onNodeWithTag(testTag = "wire_connect_cell_$cell").performClick()
            mainClock.advanceTimeByFrame()
            if (score() > 0) return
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

    /**
     * Reads the open sides of every piece of a dealt board from the pixels of the board, a side being open when it differs in color from the corner of its cell.
     * A platform that captures images without drawing them, like Robolectric's legacy graphics, shows no piece at all.
     *
     * @return The open sides of each cell as bits, or `null` when the capture shows no piece.
     */
    private fun ComposeUiTest.readWires(): List<Int>? {
        val pixels = onRoot().captureToImage().toPixelMap()
        return (0 until SIDE * SIDE).map { cell ->
            val bounds = onNodeWithTag(testTag = "wire_connect_cell_$cell").fetchSemanticsNode().boundsInRoot
            val background = pixels.at(offset = Offset(x = bounds.left + bounds.width * 0.25f, y = bounds.top + bounds.height * 0.25f))
            val points = listOf(
                Offset(x = bounds.center.x, y = bounds.top + bounds.height * SIDE_INSET),
                Offset(x = bounds.right - bounds.width * SIDE_INSET, y = bounds.center.y),
                Offset(x = bounds.center.x, y = bounds.bottom - bounds.height * SIDE_INSET),
                Offset(x = bounds.left + bounds.width * SIDE_INSET, y = bounds.center.y),
            )
            sides.zip(other = points).filter { (_, point) -> pixels.at(offset = point).differsFrom(other = background) }.sumOf { it.first }
        }.takeIf { wires -> wires.any { it != 0 } }
    }

    /**
     * Gets the color of a pixel.
     *
     * @param offset The pixel's position.
     * @return The pixel's color.
     */
    private fun PixelMap.at(offset: Offset): Color = this[offset.x.toInt(), offset.y.toInt()]

    /**
     * Checks whether two colors are clearly apart.
     *
     * @param other The color to compare with.
     * @return `true` if the channels differ by more than anti-aliasing would.
     */
    private fun Color.differsFrom(other: Color): Boolean =
        abs(x = red - other.red) + abs(x = green - other.green) + abs(x = blue - other.blue) > 0.1f

    /**
     * Turns the open sides of a cell a quarter clockwise.
     *
     * @return The open sides after the turn.
     */
    private fun Int.turned(): Int = ((this shl 1) or (this shr 3)) and 0xF

    /**
     * Gets the side facing the given side from the cell next to it.
     *
     * @param side A side of a cell.
     * @return The opposite side.
     */
    private fun opposite(side: Int): Int = ((side shl 2) or (side shr 2)) and 0xF

    /**
     * Gets the cell next to a cell on one of its sides.
     *
     * @param cell The cell's index.
     * @param side The side of the cell.
     * @return The index of the cell on that side, or `null` at the edge of the board.
     */
    private fun neighbour(cell: Int, side: Int): Int? = when (side) {
        1 -> (cell - SIDE).takeIf { it >= 0 }
        2 -> (cell + 1).takeIf { it % SIDE != 0 }
        4 -> (cell + SIDE).takeIf { it < SIDE * SIDE }
        else -> (cell - 1).takeIf { cell % SIDE != 0 }
    }

    /**
     * Finds the cells the cable reaches from the [SOURCE], following sides open on both cells they join.
     *
     * @return The indexes of the cells reached, the [SOURCE] included.
     */
    private fun List<Int>.powered(): Set<Int> {
        val reached = mutableSetOf(SOURCE)
        val pending = mutableListOf(SOURCE)
        while (pending.isNotEmpty()) {
            val cell = pending.removeAt(index = pending.lastIndex)
            sides.filter { this[cell] and it != 0 }.forEach { side ->
                val next = neighbour(cell = cell, side = side) ?: return@forEach
                if (this[next] and opposite(side = side) != 0 && reached.add(element = next)) pending.add(element = next)
            }
        }
        return reached
    }

    /**
     * Gets the quarter turns that give a piece every one of the required sides.
     *
     * @param piece The open sides of the piece.
     * @param required The sides that have to be open.
     * @return The number of quarter turns, or `null` if no turn gives the piece those sides.
     */
    private fun turnsFor(piece: Int, required: Int): Int? =
        (0 until 4).firstOrNull { count -> (0 until count).fold(initial = piece) { open, _ -> open.turned() } and required == required }

    /**
     * Searches for a path of cells from the last cell of a path to the [SINK] whose pieces can be turned to join each cell to the next.
     *
     * @param wires The open sides of each cell.
     * @param path The cells walked so far.
     * @param entry The side of the last cell facing the cell before it, or `0` for the [SOURCE].
     * @return The cells of the path with the quarter turns each needs, or `null` if this path can't reach the [SINK].
     */
    private fun route(wires: List<Int>, path: List<Int>, entry: Int): List<Pair<Int, Int>>? {
        val cell = path.last()
        if (cell == SINK) return turnsFor(piece = wires[cell], required = entry)?.let { listOf(cell to it) }
        return sides.firstNotNullOfOrNull { exit ->
            val next = neighbour(cell = cell, side = exit)?.takeIf { it !in path } ?: return@firstNotNullOfOrNull null
            val turns = turnsFor(piece = wires[cell], required = entry or exit) ?: return@firstNotNullOfOrNull null
            route(wires = wires, path = path + next, entry = opposite(side = exit))?.let { listOf(cell to turns) + it }
        }
    }
}
