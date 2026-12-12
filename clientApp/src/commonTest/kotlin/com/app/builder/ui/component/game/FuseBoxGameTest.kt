package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.FuseBoxGame

/** The number of switches on each side of the box. */
private const val SIDE = 3

/** A box with every light on. */
private val everyLightOn = List(size = SIDE * SIDE) { true }

class FuseBoxGameTest: TestCase() {

    /** Verifies that the box shows every light on and ignores clicks until a round is started. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { FuseBoxGame(best = 85) }

        assertEquals(expected = everyLightOn, actual = readLights())
        onNodeWithText(text = "game_best: 85").assertExists()
        onNodeWithText(text = "game_fuse_box_hint").assertExists()
        onNodeWithTag(testTag = "fuse_box_cell_0").assertIsNotEnabled()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /** Verifies that starting a round turns some lights off, shows the full score and disables the start button. */
    @Test
    fun startingScramblesTheLights() = runUITest {
        setUI { FuseBoxGame() }

        onNodeWithTag(testTag = "game_start").performClick()

        assertNotEquals(illegal = everyLightOn, actual = readLights())
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 100")
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that a switch changes its own light and the ones beside, above and below it, and costs five points. */
    @Test
    fun switchFlipsItsNeighbours() = runUITest {
        setUI { FuseBoxGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        val lights = readLights()
        // Flipping a switch that turns every light on would end the round, so a switch that does not is picked.
        val cell = lights.indices.first { lights.flip(cell = it) != everyLightOn }

        onNodeWithTag(testTag = "fuse_box_cell_$cell").performClick()

        assertEquals(expected = lights.flip(cell = cell), actual = readLights())
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 95")
    }

    /** Verifies that turning every light on ends the round, reporting a hundred points less five for each flip. */
    @Test
    fun turningEveryLightOnEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        setUI { FuseBoxGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        val flips = solve(lights = readLights())
        flips.forEach { onNodeWithTag(testTag = "fuse_box_cell_$it").performClick() }

        val score = 100 - 5 * flips.size
        assertTrue(actual = flips.isNotEmpty())
        assertEquals(expected = everyLightOn, actual = readLights())
        assertEquals(expected = listOf(score), actual = scores)
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: $score")
        onNodeWithText(text = "game_best: $score").assertExists()
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithTag(testTag = "fuse_box_cell_0").assertIsNotEnabled()
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { FuseBoxGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_fuse_box_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /**
     * Reads whether the light of each cell of the box is on.
     *
     * @return The lights by cell.
     */
    private fun ComposeUiTest.readLights(): List<Boolean> = (0 until SIDE * SIDE).map { cell ->
        onNodeWithTag(testTag = "fuse_box_cell_$cell").fetchSemanticsNode().config[SemanticsProperties.Selected]
    }

    /**
     * Flips a switch, which changes its light and the lights beside, above and below it.
     *
     * @param cell The cell of the switch.
     * @return The lights after the flip.
     */
    private fun List<Boolean>.flip(cell: Int): List<Boolean> = mapIndexed { index, on ->
        if (abs(n = index % SIDE - cell % SIDE) + abs(n = index / SIDE - cell / SIDE) <= 1) !on else on
    }

    /**
     * Finds the fewest switches that turn every light on, by trying every set of switches.
     *
     * @param lights The lights by cell.
     * @return The cells of the switches to flip.
     */
    private fun solve(lights: List<Boolean>): List<Int> = (0 until (1 shl SIDE * SIDE))
        .map { set -> lights.indices.filter { set and (1 shl it) != 0 } }
        .sortedBy { it.size }
        .first { cells -> cells.fold(initial = lights) { flipped, cell -> flipped.flip(cell = cell) } == everyLightOn }
}
