package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
import com.app.builder.ui.game.RoutePlannerGame

/** The number of cells on each side of the floor. */
private const val SIDE = 5

/** The cell of the entrance: the bottom left corner. */
private const val ENTRANCE = SIDE * (SIDE - 1)

class RoutePlannerGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given and no equipment to click. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { RoutePlannerGame(best = 42) }

        assertEquals(expected = emptyList(), actual = readStops())
        onNodeWithText(text = "game_best: 42").assertExists()
        onNodeWithText(text = "game_route_planner_hint").assertExists()
    }

    /** Verifies that starting a round places four pieces of equipment away from the entrance and disables the start button. */
    @Test
    fun startingPlacesTheEquipment() = runUITest {
        setUI { RoutePlannerGame() }

        onNodeWithTag(testTag = "game_start").performClick()

        val stops = readStops()
        assertEquals(expected = 4, actual = stops.size)
        assertFalse(actual = ENTRANCE in stops)
        onNodeWithTag(testTag = "game_stop").assertExists()
    }

    /** Verifies that equipment clicked shows the order it is visited in and cannot be clicked again. */
    @Test
    fun visitedEquipmentShowsItsOrder() = runUITest {
        setUI { RoutePlannerGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        val stops = readStops()

        onNodeWithTag(testTag = "route_planner_cell_${stops[0]}").performClick()
        onNodeWithTag(testTag = "route_planner_cell_${stops[1]}").performClick()

        onNodeWithTag(testTag = "route_planner_cell_${stops[0]}").assertTextEquals("1").assertIsNotEnabled()
        onNodeWithTag(testTag = "route_planner_cell_${stops[1]}").assertTextEquals("2").assertIsNotEnabled()
        assertEquals(expected = stops.drop(n = 2), actual = readStops())
    }

    /** Verifies that the shortest route scores ten points and deals a floor with one more piece of equipment. */
    @Test
    fun shortestRouteScoresTen() = runUITest {
        setUI { RoutePlannerGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        walk(route = routes(stops = readStops()).minBy { it.routeSteps() })

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 10")
        assertEquals(expected = 5, actual = readStops().size)
    }

    /** Verifies that a route scores ten points less one for each step it takes over the shortest one, and never less than zero. */
    @Test
    fun longerRouteScoresLess() = runUITest {
        setUI { RoutePlannerGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        val routes = routes(stops = readStops())
        val longest = routes.maxBy { it.routeSteps() }
        val extra = longest.routeSteps() - routes.minOf { it.routeSteps() }
        walk(route = longest)

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: ${max(a = 0, b = 10 - extra)}")
    }

    /** Verifies that the round ends after five floors, reporting the points of them all. */
    @Test
    fun roundEndsAfterFiveFloors() = runUITest {
        val scores = mutableListOf<Int>()
        setUI { RoutePlannerGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        repeat(times = 5) { floor ->
            assertTrue(actual = scores.isEmpty(), message = "Ended on floor $floor")
            walk(route = routes(stops = readStops()).minBy { it.routeSteps() })
        }

        assertEquals(expected = listOf(50), actual = scores)
        assertEquals(expected = emptyList(), actual = readStops())
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 50").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { RoutePlannerGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_route_planner_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /**
     * Reads the cells of the equipment still to visit, which are the only cells that can be clicked.
     *
     * @return The cells, in board order.
     */
    private fun ComposeUiTest.readStops(): List<Int> = (0 until SIDE * SIDE).filter { cell ->
        SemanticsProperties.Disabled !in onNodeWithTag(testTag = "route_planner_cell_$cell").fetchSemanticsNode().config
    }

    /**
     * Clicks the equipment of a route, in order.
     *
     * @param route The cells to click.
     */
    private fun ComposeUiTest.walk(route: List<Int>) {
        route.forEach { onNodeWithTag(testTag = "route_planner_cell_$it").performClick() }
    }

    /**
     * Counts the steps of a route that starts at the entrance, walking along rows and columns.
     *
     * @return The number of steps.
     */
    private fun List<Int>.routeSteps(): Int = (listOf(ENTRANCE) + this).zipWithNext { one, other ->
        abs(n = one % SIDE - other % SIDE) + abs(n = one / SIDE - other / SIDE)
    }.sum()

    /**
     * Lists every order the stops can be visited in.
     *
     * @param stops The cells to visit.
     * @return Every route through the stops.
     */
    private fun routes(stops: List<Int>): List<List<Int>> =
        if (stops.size <= 1) listOf(stops) else stops.flatMap { first -> routes(stops = stops - first).map { listOf(first) + it } }
}
