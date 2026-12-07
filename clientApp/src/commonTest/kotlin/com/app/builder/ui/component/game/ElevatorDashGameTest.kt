package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase

/** The number of floors of the building. */
private const val FLOORS = 5

/** The time the lift takes to move a floor. */
private const val FLOOR_MILLIS = 200L

/**
 * A waiting passenger as read from the floors.
 *
 * @property from The floor the passenger waits on.
 * @property to The floor the passenger wants to reach.
 */
private data class SeenPassenger(val from: Int, val to: Int)

class ElevatorDashGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given, the first passenger's patience and no passenger. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { ElevatorDashGame(best = 7) }

        onNodeWithText(text = "game_best: 7").assertExists()
        onNodeWithText(text = "game_time: 8.0").assertExists()
        onNodeWithText(text = "game_elevator_dash_hint").assertExists()
        onNodeWithTag(testTag = "elevator_dash_floor_0").assertIsNotEnabled()
        assertNull(actual = waitingPassenger())
    }

    /** Verifies that a round puts a passenger on a floor above the lift, wanting to go to another floor, and counts their patience down. */
    @Test
    fun roundStartsWithAWaitingPassenger() = runUITest {
        mainClock.autoAdvance = false
        setUI { ElevatorDashGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()

        val passenger = assertNotNull(actual = waitingPassenger())
        assertNotEquals(illegal = 0, actual = passenger.from)
        assertNotEquals(illegal = passenger.from, actual = passenger.to)
        onNodeWithTag(testTag = "game_start").assertIsNotEnabled()

        mainClock.advanceTimeBy(milliseconds = 1000L)
        onNodeWithText(text = "game_time: 8.0").assertDoesNotExist()
    }

    /** Verifies that taking the lift to the passenger picks them up and taking it to their floor scores a point and brings the next passenger. */
    @Test
    fun deliveringAPassengerScores() = runUITest {
        mainClock.autoAdvance = false
        setUI { ElevatorDashGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        val passenger = assertNotNull(actual = waitingPassenger())

        sendLift(from = 0, to = passenger.from)
        assertNull(actual = waitingPassenger())
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")

        sendLift(from = passenger.from, to = passenger.to)
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")
        val next = assertNotNull(actual = waitingPassenger())
        assertNotEquals(illegal = passenger.to, actual = next.from)
    }

    /** Verifies that the round ends when a passenger's patience runs out, reporting the score. */
    @Test
    fun roundEndsWhenPatienceRunsOut() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { ElevatorDashGame(best = 0, onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        val passenger = assertNotNull(actual = waitingPassenger())
        sendLift(from = 0, to = passenger.from)
        sendLift(from = passenger.from, to = passenger.to)
        mainClock.advanceTimeBy(milliseconds = 8000L)

        assertEquals(expected = listOf(1), actual = scores)
        assertNull(actual = waitingPassenger())
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 1").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithTag(testTag = "elevator_dash_floor_0").assertIsNotEnabled()
    }

    /**
     * Clicks a floor and advances the clock until the lift has reached it.
     *
     * @param from The floor the lift is on.
     * @param to The floor to send the lift to.
     */
    private fun ComposeUiTest.sendLift(from: Int, to: Int) {
        onNodeWithTag(testTag = "elevator_dash_floor_$to").performClick()
        mainClock.advanceTimeBy(milliseconds = FLOOR_MILLIS * abs(n = to - from) + 250L)
    }

    /**
     * Finds the waiting passenger by the floor showing where they want to go.
     *
     * @return The passenger, or `null` when no passenger is waiting.
     */
    private fun ComposeUiTest.waitingPassenger(): SeenPassenger? = (0 until FLOORS).firstNotNullOfOrNull { floor ->
        onNodeWithTag(testTag = "elevator_dash_floor_$floor").fetchSemanticsNode().config.getOrNull(key = SemanticsProperties.Text)
            ?.map { it.text }?.firstOrNull { it.startsWith(prefix = "→ ") }
            ?.let { SeenPassenger(from = floor, to = it.removePrefix(prefix = "→ ").toInt()) }
    }
}
