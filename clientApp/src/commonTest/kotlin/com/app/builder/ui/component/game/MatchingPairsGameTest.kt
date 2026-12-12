package com.app.builder.ui.component.game

import kotlin.math.max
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
import com.app.builder.ui.game.MatchingPairsGame

/** The number of cards on the board. */
private const val CARDS = 16

/** The time two cards that are not a pair stay face up, with a margin. */
private const val TURN_BACK_MILLIS = 800L

class MatchingPairsGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given, with every card disabled. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { MatchingPairsGame(best = 92) }

        onNodeWithText(text = "game_best: 92").assertExists()
        onNodeWithText(text = "game_matching_pairs_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
        (0 until CARDS).forEach { onNodeWithTag(testTag = "matching_pairs_card_$it").assertIsNotEnabled() }
    }

    /** Verifies that two cards turned either stay face up as a pair or turn back and take four points off. */
    @Test
    fun turningTwoCardsMatchesOrCostsPoints() = runUITest {
        mainClock.autoAdvance = false
        setUI { MatchingPairsGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 100")
        onNodeWithTag(testTag = "game_stop").assertExists()

        val matched = turn(one = 0, other = 1)

        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: ${if (matched) 100 else 96}")
        onNodeWithTag(testTag = "matching_pairs_card_2").assertIsEnabled()
    }

    /** Verifies that finding every pair ends the round, reporting a hundred points less four for each wrong pair. */
    @Test
    fun findingEveryPairEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { MatchingPairsGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeByFrame()
        var misses = 0
        val unmatched = (0 until CARDS).toMutableList()
        while (unmatched.isNotEmpty()) {
            val one = unmatched.removeAt(index = 0)
            val other = unmatched.first { other -> turn(one = one, other = other).also { if (!it) misses++ } }
            unmatched.remove(element = other)
        }

        val score = max(a = 0, b = 100 - 4 * misses)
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
        setUI { MatchingPairsGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_matching_pairs_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /**
     * Turns two cards and advances the clock until they have either stayed face up or turned back.
     *
     * @param one The index of the first card.
     * @param other The index of the second card.
     * @return `true` if the cards are a pair.
     */
    private fun ComposeUiTest.turn(one: Int, other: Int): Boolean {
        onNodeWithTag(testTag = "matching_pairs_card_$one").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "matching_pairs_card_$other").performClick()
        mainClock.advanceTimeBy(milliseconds = TURN_BACK_MILLIS)
        return SemanticsProperties.Disabled in onNodeWithTag(testTag = "matching_pairs_card_$one").fetchSemanticsNode().config
    }
}
