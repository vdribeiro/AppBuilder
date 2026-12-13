package com.app.builder.ui.navigation.design

import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.app.builder.data.theme.CustomTheme
import com.app.builder.data.theme.ThemeCache
import com.app.builder.ui.ShapeRole

class DesignShapesScreenTest: DesignScreenTestCase() {

    /** Verifies that the shapes section displays the corner shape scale. */
    @Test
    fun designShapesSection() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()

        onNodeWithText(text = "Extra small (4dp)").assertIsDisplayed()
    }

    /** Verifies that applying a corner radius from the shape picker updates the theme and reports it. */
    @Test
    fun designShapesApplyRadius() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()

        onNodeWithTag(testTag = "shape_swatch_${ShapeRole.MEDIUM.name}").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "shape_picker_dialog").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_picker_radius").performSemanticsAction(key = SemanticsActions.SetProgress) { it(20f) }
        waitForIdle()
        mainClock.advanceTimeByFrame()
        onNodeWithText(text = "20dp").assertIsDisplayed()
        onNodeWithText(text = "shape_picker_apply").performClick()
        mainClock.advanceTimeByFrame()

        val expected = CustomTheme(shapes = mapOf(ShapeRole.MEDIUM.name to 20f))
        assertEquals(expected = expected, actual = store.savedTheme)
        assertEquals(expected = expected, actual = ThemeCache.value)
        onNodeWithText(text = "Medium (20dp)").assertIsDisplayed()
    }

    /** Verifies that the shape scale slider scales every default corner radius at once up to 170%, which keeps every radius within the picker's 50 dp, reports the theme when released, and restores the defaults at a scale of 1. */
    @Test
    fun designShapesScaleEveryRadius() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()
        onNodeWithText(text = "All shapes (100%)").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_scale").performSemanticsAction(key = SemanticsActions.SetProgress) { it(2f) }
        waitForIdle()
        mainClock.advanceTimeByFrame()

        val largest = CustomTheme(shapes = ShapeRole.entries.associate { it.name to (it.radius.value * 1.7f).roundToInt().toFloat() })
        assertEquals(expected = largest, actual = ThemeCache.value)
        assertEquals(expected = largest, actual = store.savedTheme)
        onNodeWithText(text = "All shapes (170%)").assertIsDisplayed()
        onNodeWithText(text = "Extra large (48dp)").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_scale").performSemanticsAction(key = SemanticsActions.SetProgress) { it(1f) }
        waitForIdle()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = CustomTheme(), actual = ThemeCache.value)
        assertEquals(expected = CustomTheme(), actual = store.savedTheme)
        onNodeWithText(text = "Medium (12dp)").assertIsDisplayed()
    }

    /** Verifies that resetting a corner radius from the shape picker restores its default. */
    @Test
    fun designShapesResetRadius() = runUITest {
        ThemeCache.setShape(role = ShapeRole.MEDIUM.name, radius = 0f)
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()

        onNodeWithTag(testTag = "shape_swatch_${ShapeRole.MEDIUM.name}").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithText(text = "shape_picker_reset").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = CustomTheme(), actual = store.savedTheme)
        onNodeWithText(text = "Medium (12dp)").assertIsDisplayed()
    }
}
