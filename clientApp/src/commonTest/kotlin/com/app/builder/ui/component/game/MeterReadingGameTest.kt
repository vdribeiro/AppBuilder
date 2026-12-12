package com.app.builder.ui.component.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.test.TestCase
import com.app.builder.ui.game.MeterReadingGame

class MeterReadingGameTest: TestCase() {

    /** Verifies that the game waits to be started, showing the best score given and an empty display. */
    @Test
    fun waitsToBeStarted() = runUITest {
        setUI { MeterReadingGame(best = 4) }

        assertEquals(expected = "", actual = readDisplay())
        onNodeWithText(text = "game_best: 4").assertExists()
        onNodeWithText(text = "game_meter_reading_hint").assertExists()
        onNodeWithTag(testTag = "meter_reading_key_1").assertIsNotEnabled()
    }

    /** Verifies that a round shows a reading of three digits for a moment, with the keypad disabled, and then hides it. */
    @Test
    fun readingIsShownForAMoment() = runUITest {
        mainClock.autoAdvance = false
        setUI { MeterReadingGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)

        val reading = readDisplay()
        assertTrue(actual = reading.length == 3 && reading.all { it.isDigit() }, message = reading)
        onNodeWithTag(testTag = "meter_reading_key_0").assertIsNotEnabled()
        onNodeWithTag(testTag = "game_stop").assertExists()

        waitForReadingToHide(length = reading.length)

        assertEquals(expected = "___", actual = readDisplay())
        onNodeWithTag(testTag = "meter_reading_key_0").assertIsEnabled()
    }

    /** Verifies that typing the reading back scores a point and shows a reading one digit longer. */
    @Test
    fun typingTheReadingScores() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { MeterReadingGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        val first = readDisplay()
        waitForReadingToHide(length = first.length)

        type(digits = first.take(n = 2))
        mainClock.advanceTimeByFrame()
        assertEquals(expected = first.take(n = 2) + "_", actual = readDisplay())
        type(digits = first.drop(n = 2))
        mainClock.advanceTimeBy(milliseconds = 100L)

        val second = readDisplay()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 1")
        assertEquals(expected = 4, actual = second.length)
        assertTrue(actual = second != first)
        assertEquals(expected = emptyList(), actual = scores)
    }

    /** Verifies that the delete key removes the digit typed last and is disabled while nothing is typed. */
    @Test
    fun deleteRemovesTheLastDigit() = runUITest {
        mainClock.autoAdvance = false
        setUI { MeterReadingGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        val reading = readDisplay()
        waitForReadingToHide(length = reading.length)
        onNodeWithTag(testTag = "meter_reading_key_delete").assertIsNotEnabled()

        type(digits = reading.take(n = 2))
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "meter_reading_key_delete").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = reading.take(n = 1) + "__", actual = readDisplay())
    }

    /** Verifies that a wrong reading ends the round, reporting the readings typed back before it. */
    @Test
    fun wrongReadingEndsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { MeterReadingGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        val first = readDisplay()
        waitForReadingToHide(length = first.length)
        type(digits = first)
        mainClock.advanceTimeBy(milliseconds = 100L)

        val second = readDisplay()
        waitForReadingToHide(length = second.length)
        type(digits = second.dropLast(n = 1) + ((second.last().digitToInt() + 1) % 10))
        mainClock.advanceTimeByFrame()

        assertEquals(expected = listOf(1), actual = scores)
        onNodeWithText(text = "game_over").assertExists()
        onNodeWithText(text = "game_best: 1").assertExists()
        onNodeWithTag(testTag = "game_start").assertIsEnabled()
        onNodeWithTag(testTag = "meter_reading_key_0").assertIsNotEnabled()
    }

    /** Verifies that starting again resets the score and shows a new three digit reading. */
    @Test
    fun startingAgainResetsTheScore() = runUITest {
        mainClock.autoAdvance = false
        setUI { MeterReadingGame() }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        val first = readDisplay()
        waitForReadingToHide(length = first.length)
        type(digits = first.dropLast(n = 1) + ((first.last().digitToInt() + 1) % 10))
        mainClock.advanceTimeByFrame()

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)

        assertEquals(expected = 3, actual = readDisplay().length)
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /** Verifies that the stop button abandons the round without reporting a score, leaving the game waiting to be started. */
    @Test
    fun stoppingAbandonsTheRound() = runUITest {
        val scores = mutableListOf<Int>()
        mainClock.autoAdvance = false
        setUI { MeterReadingGame(onScore = { scores.add(element = it) }) }

        onNodeWithTag(testTag = "game_start").performClick()
        mainClock.advanceTimeBy(milliseconds = 100L)
        onNodeWithTag(testTag = "game_stop").performClick()
        mainClock.advanceTimeBy(milliseconds = 70_000L)

        assertEquals(expected = emptyList(), actual = scores)
        onNodeWithTag(testTag = "game_start").assertExists()
        onNodeWithText(text = "game_meter_reading_hint").assertExists()
        onNodeWithTag(testTag = "game_score", useUnmergedTree = true).assertTextEquals("game_score: 0")
    }

    /**
     * Reads the text on the meter's display.
     *
     * @return The digits or blanks shown, without the spaces between them.
     */
    private fun ComposeUiTest.readDisplay(): String =
        onNode(matcher = hasAnyAncestor(matcher = hasTestTag(testTag = "meter_reading_display")) and SemanticsMatcher.keyIsDefined(key = SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(separator = "") { it.text }.replace(oldValue = " ", newValue = "")

    /**
     * Advances the clock past the time a reading is shown for.
     *
     * @param length The number of digits of the reading.
     */
    private fun ComposeUiTest.waitForReadingToHide(length: Int) {
        mainClock.advanceTimeBy(milliseconds = 1000L + 350L * length + 100L)
    }

    /**
     * Clicks the keypad keys of the given digits, in order.
     *
     * @param digits The digits to type.
     */
    private fun ComposeUiTest.type(digits: String) {
        digits.forEach { onNodeWithTag(testTag = "meter_reading_key_$it").performClick() }
    }
}
