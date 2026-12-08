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

/** The number of teams. */
private const val TEAMS = 3

class WorkOrderSortGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given, two teams and no order. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { WorkOrderSortGame(best = 14) }

        assertEquals(expected = null, actual = orderTeam())
        onNodeWithText(text = "game_best: 14").assertExists()
        onNodeWithText(text = "game_work_order_sort_hint").assertExists()
        onNodeWithTag(testTag = "work_order_sort_team_0").assertIsNotEnabled()
        onNodeWithTag(testTag = "work_order_sort_team_1").assertIsNotEnabled()
        onNodeWithTag(testTag = "work_order_sort_team_2").assertDoesNotExist()
    }

    /** Verifies that sending an order to its team scores a point and shows another order. */
    @Test
    fun rightTeamScores() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { WorkOrderSortGame(onScore = { scores.add(element = it) }) }

        startRound()
        sortOrder()

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")
        assertEquals(expected = true, actual = orderTeam() != null)
        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertIsNotEnabled()
    }

    /** Verifies that sending an order to another team ends the round, reporting the orders sorted before it. */
    @Test
    fun wrongTeamEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { WorkOrderSortGame(onScore = { scores.add(element = it) }) }

        startRound()
        sortOrder()
        onNodeWithTag(testTag = "work_order_sort_team_${1 - (orderTeam() ?: error(message = "No order"))}").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = listOf(1), actual = scores)
        assertEquals(expected = null, actual = orderTeam())
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 1").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that an order left for longer than its time ends the round. */
    @Test
    fun orderLeftTooLongEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { WorkOrderSortGame(onScore = { scores.add(element = it) }) }

        startRound()
        mainClock.advanceTimeBy(milliseconds = 2000L)
        assertEquals(expected = emptyList(), actual = scores)

        mainClock.advanceTimeBy(milliseconds = 1000L)

        assertEquals(expected = listOf(0), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that the third team joins once eight orders are sorted. */
    @Test
    fun thirdTeamJoinsAtEightOrders() = runUITest {
        mainClock.autoAdvance = false
        setUI { WorkOrderSortGame() }

        startRound()
        repeat(times = 7) { sortOrder() }
        onNodeWithTag(testTag = "work_order_sort_team_2").assertDoesNotExist()

        sortOrder()

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 8")
        onNodeWithTag(testTag = "work_order_sort_team_2").assertIsEnabled()
    }

    /** Clicks the start button and advances the clock a frame so the first order is shown. */
    private fun ComposeUiTest.startRound() {
        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
    }

    /** Sends the order shown to its team and advances the clock a frame so the next order is shown. */
    private fun ComposeUiTest.sortOrder() {
        onNodeWithTag(testTag = "work_order_sort_team_${orderTeam() ?: error(message = "No order")}").performClick()
        mainClock.advanceTimeByFrame()
    }

    /**
     * Reads the team of the order shown.
     *
     * @return The index of the team, or `null` while no order is shown.
     */
    private fun ComposeUiTest.orderTeam(): Int? = (0 until TEAMS).firstOrNull { team ->
        onAllNodesWithTag(testTag = "work_order_sort_order_team_$team", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
}
