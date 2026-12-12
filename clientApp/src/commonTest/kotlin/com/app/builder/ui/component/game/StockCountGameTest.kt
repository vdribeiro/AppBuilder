package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.StockCountGame

/** The number of kinds of part. */
private const val KINDS = 3

/** The prefix of the tag of an answer, followed by the answer. */
private const val ANSWER_TAG = "stock_count_answer_"

class StockCountGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given and an empty shelf. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { StockCountGame(best = 7) }

        assertEquals(expected = 0, actual = countParts().sum())
        onNodeWithText(text = "game_best: 7").assertExists()
        onNodeWithText(text = "game_stock_count_hint").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that a round shows a shelf of six parts for a moment, with the answers disabled, and then hides it and asks about one kind of part. */
    @Test
    fun shelfIsShownForAMoment() = runUITest {
        mainClock.autoAdvance = false
        setUI { StockCountGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)

        val parts = countParts()
        val answers = readAnswers()
        assertEquals(expected = 6, actual = parts.sum())
        assertEquals(expected = null, actual = readAsked())
        assertEquals(expected = 4, actual = answers.toSet().size)
        answers.forEach { onNodeWithTag(testTag = "$ANSWER_TAG$it").assertIsNotEnabled() }
        onNodeWithTag(testTag = "game_stop").assertExists()

        waitForShelfToHide(parts = parts.sum())

        val asked = readAsked()
        assertEquals(expected = 0, actual = countParts().sum())
        assertTrue(actual = asked != null && parts[asked] in answers)
        answers.forEach { onNodeWithTag(testTag = "$ANSWER_TAG$it").assertIsEnabled() }
    }

    /** Verifies that the right answer scores a point and shows a shelf with two more parts. */
    @Test
    fun rightAnswerScores() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { StockCountGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        val parts = countParts()
        waitForShelfToHide(parts = parts.sum())

        onNodeWithTag(testTag = "$ANSWER_TAG${parts[readAsked() ?: error(message = "No question asked")]}").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")
        assertEquals(expected = 8, actual = countParts().sum())
        assertEquals(expected = emptyList(), actual = scores)
    }

    /** Verifies that a wrong answer ends the round, reporting the right answers given before it. */
    @Test
    fun wrongAnswerEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { StockCountGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        val parts = countParts()
        waitForShelfToHide(parts = parts.sum())
        val count = parts[readAsked() ?: error(message = "No question asked")]

        onNodeWithTag(testTag = "$ANSWER_TAG${readAnswers().first { it != count }}").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = listOf(0), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { StockCountGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_stock_count_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /**
     * Counts the parts of each kind shown on the shelf.
     *
     * @return The number of parts by kind.
     */
    private fun ComposeUiTest.countParts(): List<Int> = (0 until KINDS).map { kind ->
        onAllNodesWithTag(testTag = "stock_count_part_$kind", useUnmergedTree = true).fetchSemanticsNodes().size
    }

    /**
     * Reads the kind of part the question asks about.
     *
     * @return The kind, or `null` while no question is shown.
     */
    private fun ComposeUiTest.readAsked(): Int? = (0 until KINDS).firstOrNull { kind ->
        onAllNodesWithTag(testTag = "stock_count_asked_$kind", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    /**
     * Reads the answers offered, from the tags of their cards.
     *
     * @return The answers, in the order shown.
     */
    private fun ComposeUiTest.readAnswers(): List<Int> =
        onAllNodes(matcher = SemanticsMatcher(description = "is an answer") { it.config.getOrNull(key = SemanticsProperties.TestTag)?.startsWith(prefix = ANSWER_TAG) == true })
            .fetchSemanticsNodes()
            .mapNotNull { it.config[SemanticsProperties.TestTag].removePrefix(prefix = ANSWER_TAG).toIntOrNull() }

    /**
     * Advances the clock past the time a shelf is shown for.
     *
     * @param parts The number of parts on the shelf.
     */
    private fun ComposeUiTest.waitForShelfToHide(parts: Int) {
        mainClock.advanceTimeBy(milliseconds = 1200L + 120L * parts + 100L)
    }
}
