package com.app.builder.ui.navigation.design

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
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
        onNode(matcher = hasScrollToIndexAction()).performScrollToIndex(index = ShapeRole.entries.size)
        mainClock.advanceTimeByFrame()
        onNodeWithText(text = "Extra large (56%)").assertIsDisplayed()
    }

    /** Verifies that a shape's slider stores its corner radius in dp, reporting the theme when released. */
    @Test
    fun designShapesSetRadius() = runUITest {
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()
        onNodeWithTag(testTag = "shape_reset_${ShapeRole.MEDIUM.name}").assertIsNotEnabled()

        onNodeWithTag(testTag = "shape_radius_${ShapeRole.MEDIUM.name}").performSemanticsAction(key = SemanticsActions.SetProgress) { it(40f) }
        waitForIdle()
        mainClock.advanceTimeByFrame()

        val expected = CustomTheme(shapes = mapOf(ShapeRole.MEDIUM.name to 20f))
        assertEquals(expected = expected, actual = store.savedTheme)
        assertEquals(expected = expected, actual = ThemeCache.value)
        onNodeWithText(text = "Medium (40%)").assertIsDisplayed()
        onNodeWithTag(testTag = "shape_reset_${ShapeRole.MEDIUM.name}").assertIsEnabled()
        ThemeCache.setShapes(radii = emptyMap())
    }

    /** Verifies that resetting all restores every default and reports it. */
    @Test
    fun designShapesResetAll() = runUITest {
        ThemeCache.setShapes(radii = ShapeRole.entries.associate { it.name to 50f })
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()
        onNodeWithText(text = "Extra small (100%)").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_reset_all").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = CustomTheme(), actual = ThemeCache.value)
        assertEquals(expected = CustomTheme(), actual = store.savedTheme)
        onNodeWithText(text = "Extra small (8%)").assertIsDisplayed()
    }

    /** Verifies that a shape's reset button restores its default and is then disabled. */
    @Test
    fun designShapesResetRadius() = runUITest {
        ThemeCache.setShape(role = ShapeRole.MEDIUM.name, radius = 0f)
        val store = store { RecordingStore() }
        setShowcase { DesignShapesScreen(sessionStore = sessionStore, store = store) }
        waitForIdle()
        onNodeWithText(text = "Medium (0%)").assertIsDisplayed()

        onNodeWithTag(testTag = "shape_reset_${ShapeRole.MEDIUM.name}").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(expected = CustomTheme(), actual = store.savedTheme)
        onNodeWithText(text = "Medium (24%)").assertIsDisplayed()
        onNodeWithTag(testTag = "shape_reset_${ShapeRole.MEDIUM.name}").assertIsNotEnabled()
    }
}
