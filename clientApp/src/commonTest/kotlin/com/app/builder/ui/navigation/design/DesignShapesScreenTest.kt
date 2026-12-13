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

    /** Verifies that the shapes section displays the corner shape scale, each radius as a share of the largest one. */
    @Test
    fun designShapesSection() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()

        onNodeWithText(text = "Extra small (8%)").assertIsDisplayed()
        onNodeWithText(text = "Extra large (56%)").assertIsDisplayed()
    }

    /** Verifies that applying a share from the shape picker stores its corner radius in dp and reports it. */
    @Test
    fun designShapesApplyRadius() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()

        onNodeWithTag(testTag = "shape_swatch_${ShapeRole.MEDIUM.name}").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag(testTag = "shape_picker_dialog").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_picker_radius").performSemanticsAction(key = SemanticsActions.SetProgress) { it(40f) }
        waitForIdle()
        mainClock.advanceTimeByFrame()
        onNodeWithText(text = "40%").assertIsDisplayed()
        onNodeWithText(text = "shape_picker_apply").performClick()
        mainClock.advanceTimeByFrame()

        val expected = CustomTheme(shapes = mapOf(ShapeRole.MEDIUM.name to 20f))
        assertEquals(expected = expected, actual = store.savedTheme)
        assertEquals(expected = expected, actual = ThemeCache.value)
        onNodeWithText(text = "Medium (40%)").assertIsDisplayed()
    }

    /** Verifies that the slider gives every shape the same corner radius, reports the theme when released, and that resetting all restores every default. */
    @Test
    fun designShapesSetEveryRadius() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()
        onNodeWithText(text = "All shapes (24%)").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_all_radius").performSemanticsAction(key = SemanticsActions.SetProgress) { it(100f) }
        waitForIdle()
        mainClock.advanceTimeByFrame()

        val largest = CustomTheme(shapes = ShapeRole.entries.associate { it.name to 50f })
        assertEquals(expected = largest, actual = ThemeCache.value)
        assertEquals(expected = largest, actual = store.savedTheme)
        onNodeWithText(text = "All shapes (100%)").assertIsDisplayed()
        onNodeWithText(text = "Extra small (100%)").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_reset_all").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = CustomTheme(), actual = ThemeCache.value)
        assertEquals(expected = CustomTheme(), actual = store.savedTheme)
        onNodeWithText(text = "Medium (24%)").assertIsDisplayed()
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
        onNodeWithText(text = "Medium (24%)").assertIsDisplayed()
    }
}
