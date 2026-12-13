package com.app.builder.ui.navigation.design

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation3.runtime.NavKey
import com.app.builder.core.config.ClientFlags
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.showcase.feature.account.AccountShowcase
import com.app.builder.ui.showcase.feature.building.BuildingShowcase
import com.app.builder.ui.showcase.feature.config.ConfigShowcase
import com.app.builder.ui.showcase.feature.devicelocation.DeviceLocationShowcase
import com.app.builder.ui.showcase.feature.equipment.EquipmentShowcase
import com.app.builder.ui.showcase.feature.material.MaterialShowcase
import com.app.builder.ui.showcase.feature.push.PushShowcase
import com.app.builder.ui.showcase.feature.registry.RegistryShowcase
import com.app.builder.ui.showcase.feature.task.TaskShowcase
import com.app.builder.ui.showcase.feature.timepunch.TimePunchShowcase
import com.app.builder.ui.showcase.feature.translation.TranslationShowcase
import com.app.builder.ui.showcase.feature.user.UserShowcase

class DesignFeaturesScreenTest: DesignScreenTestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(design = true, showcase = true) }
    }

    /** Verifies that the features screen shows the action bar and the design section of the navigation bar, with its own route selected. */
    @Test
    fun designNavigationItems() = runUITest {
        setShowcase { DesignFeaturesScreen(sessionStore = sessionStore) }
        waitForIdle()

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        listOf("navigation_app", "navigation_design_components", "navigation_design_features", "navigation_design_colors", "navigation_design_shapes", "navigation_design_typography").forEach { text ->
            onNode(matcher = hasText(text = text) and hasAnyAncestor(matcher = hasTestTag(testTag = "navigation_bar"))).assertIsDisplayed()
        }
        onNode(matcher = isSelected() and hasText(text = "navigation_design_features")).assertIsDisplayed()
    }

    /** Verifies that without the showcase flag the catalog routes are hidden from the navigation bar while the other design routes stay. */
    @Test
    fun showcaseFlagHidesTheCatalogRoutes() = runUITest {
        ClientFlags.set { it.copy(showcase = false) }
        setShowcase { DesignFeaturesScreen(sessionStore = sessionStore) }
        waitForIdle()

        listOf("navigation_design_components", "navigation_design_features").forEach { text ->
            onNode(matcher = hasText(text = text) and hasAnyAncestor(matcher = hasTestTag(testTag = "navigation_bar"))).assertDoesNotExist()
        }
        onNode(matcher = hasText(text = "navigation_design_colors") and hasAnyAncestor(matcher = hasTestTag(testTag = "navigation_bar"))).assertIsDisplayed()
    }

    /** Verifies that selecting another design route in the navigation bar opens its screen. */
    @Test
    fun designNavigationSectionClick() = runUITest {
        setShowcase { DesignFeaturesScreen(sessionStore = sessionStore) }
        waitForIdle()

        onNodeWithText(text = "navigation_design_components").performClick()
        waitForIdle()

        assertEquals(expected = listOf<NavKey>(Screen.DesignComponents), actual = router.backStack.toList())
    }

    /** Verifies that the features screen shows the rail of features beside the first feature's showcase. */
    @Test
    fun featuresRail() = runUITest {
        setShowcase { DesignFeaturesScreen(sessionStore = sessionStore) }
        waitForIdle()

        listOf("Task", "Time Punch", "Material", "Equipment", "Building", "User").forEach { text ->
            onAllNodesWithText(text = text).onFirst().assertExists()
        }
    }

    /** Verifies that the Task showcase renders down to its last section. */
    @Test
    fun taskShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { TaskShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Editable card").assertExists()
    }

    /** Verifies that the TimePunch showcase renders down to its last section. */
    @Test
    fun timePunchShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { TimePunchShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Working hours report").assertExists()
    }

    /** Verifies that the Material showcase renders down to its last section. */
    @Test
    fun materialShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { MaterialShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Editable card").assertExists()
    }

    /** Verifies that the Equipment showcase renders down to its last section. */
    @Test
    fun equipmentShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { EquipmentShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Editable card").assertExists()
    }

    /** Verifies that the Building showcase renders down to its last section. */
    @Test
    fun buildingShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { BuildingShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Editable card").assertExists()
    }

    /** Verifies that the User showcase renders down to its last section. */
    @Test
    fun userShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { UserShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Language dialog").assertExists()
    }

    /** Verifies that the Account showcase renders down to its last section. */
    @Test
    fun accountShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { AccountShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Login").assertExists()
    }

    /** Verifies that the DeviceLocation showcase renders down to its last section. */
    @Test
    fun deviceLocationShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { DeviceLocationShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Device location card").assertExists()
    }

    /** Verifies that the Registry showcase renders down to its last section. */
    @Test
    fun registryShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { RegistryShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Registry card without payload").assertExists()
    }

    /** Verifies that the Config showcase renders down to its last section. */
    @Test
    fun configShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { ConfigShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Disabled config list").assertExists()
    }

    /** Verifies that the Translation showcase renders down to its last section. */
    @Test
    fun translationShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { TranslationShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Editable translation list").assertExists()
    }

    /** Verifies that the Push showcase renders down to its last section. */
    @Test
    fun pushShowcase() = runUITest {
        setShowcase {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) { PushShowcase() }
        }
        waitForIdle()

        onNodeWithText(text = "Push type selector").assertExists()
    }
}
