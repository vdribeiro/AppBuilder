package com.app.builder.ui.navigation.design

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

    /** Verifies that the shapes section displays the corner shape scale, each shape at its default. */
    @Test
    fun designShapesSection() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()

        onNodeWithText(text = "Extra small (default)").assertIsDisplayed()
    }

    /** Verifies that applying a roundness from the shape picker updates the theme and reports it. */
    @Test
    fun designShapesApplyRoundness() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()

        onNodeWithTag(testTag = "shape_swatch_${ShapeRole.MEDIUM.name}").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "shape_picker_dialog").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_picker_roundness").performSemanticsAction(key = SemanticsActions.SetProgress) { it(100f) }
        waitForIdle()
        mainClock.advanceTimeByFrame()
        onNodeWithText(text = "100%").assertIsDisplayed()
        onNodeWithText(text = "shape_picker_apply").performClick()
        mainClock.advanceTimeByFrame()

        val expected = CustomTheme(shapes = mapOf(ShapeRole.MEDIUM.name to 100f))
        assertEquals(expected = expected, actual = store.savedTheme)
        assertEquals(expected = expected, actual = ThemeCache.value)
        onNodeWithText(text = "Medium (100%)").assertIsDisplayed()
    }

    /** Verifies that the slider sets every shape to the same roundness, reports the theme when released, and that resetting all restores every default. */
    @Test
    fun designShapesRoundEveryShape() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()

        onNodeWithTag(testTag = "shape_roundness").performSemanticsAction(key = SemanticsActions.SetProgress) { it(40f) }
        waitForIdle()
        mainClock.advanceTimeByFrame()

        val rounded = CustomTheme(shapes = ShapeRole.entries.associate { it.name to 40f })
        assertEquals(expected = rounded, actual = ThemeCache.value)
        assertEquals(expected = rounded, actual = store.savedTheme)
        onNodeWithText(text = "All shapes (40%)").assertIsDisplayed()
        onNodeWithText(text = "Extra large (40%)").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_reset_all").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = CustomTheme(), actual = ThemeCache.value)
        assertEquals(expected = CustomTheme(), actual = store.savedTheme)
        onNodeWithText(text = "Medium (default)").assertIsDisplayed()
    }

    /** Verifies that resetting a shape from the shape picker restores its default. */
    @Test
    fun designShapesResetRoundness() = runUITest {
        ThemeCache.setShape(role = ShapeRole.MEDIUM.name, roundness = 0f)
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()

        onNodeWithTag(testTag = "shape_swatch_${ShapeRole.MEDIUM.name}").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithText(text = "shape_picker_reset").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = CustomTheme(), actual = store.savedTheme)
        onNodeWithText(text = "Medium (default)").assertIsDisplayed()
    }
}
