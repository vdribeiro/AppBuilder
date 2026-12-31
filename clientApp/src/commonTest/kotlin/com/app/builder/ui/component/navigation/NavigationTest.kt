package com.app.builder.ui.component.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.navigation3.runtime.NavKey
import com.app.builder.core.config.ClientFlags
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

class NavigationTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set {
            it.copy(
                home = true,
                tasks = true,
                files = true,
                timePunches = true,
                equipments = true,
                materials = true,
                buildings = true,
                registries = true,
                deviceLocations = true,
                notifications = true,
                nfc = true,
                camera = true,
                audio = true,
                deviceFiles = true,
                design = true,
                translations = true,
            )
        }
    }

    /** Session store holding the admin user, whose account opens every route. */
    private val sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = FakeData.adminUser, account = FakeData.adminAccount))

    /**
     * Clicks the navigation bar item with the given text.
     *
     * @param text The text of the item.
     */
    private fun ComposeUiTest.clickItem(text: String) {
        onNode(matcher = hasText(text = text) and hasAnyAncestor(matcher = hasTestTag(testTag = "navigation_bar"))).performClick()
        waitForIdle()
    }

    /** Verifies that each main section item opens its screen on top of the back stack. */
    @Test
    fun mainSectionItemsOpenTheirScreens() = runUITest {
        setUI { Navigation(sessionStore = sessionStore, selected = NavigationRoute.HOME) }
        val screens = mapOf(
            "navigation_home" to Screen.Home,
            "navigation_task" to Screen.TaskList,
            "navigation_file" to Screen.FileList,
            "navigation_time_punch" to Screen.TimePunchList,
            "navigation_equipment" to Screen.EquipmentList,
            "navigation_material" to Screen.MaterialList,
            "navigation_building" to Screen.BuildingList,
            "navigation_user" to Screen.UserList,
            "navigation_registry" to Screen.RegistryList,
            "navigation_device_location" to Screen.DeviceLocationList,
        )

        val opened = mutableListOf<NavKey>()
        screens.forEach { [text, screen] ->
            clickItem(text = text)
            opened.add(element = screen)

            assertEquals(expected = opened, actual = router.backStack.toList(), message = text)
        }
    }

    /** Verifies that the main section's system and design items open the first route of their sections on top of the back stack. */
    @Test
    fun sectionEntriesOpenTheirFirstRoutes() = runUITest {
        setUI { Navigation(sessionStore = sessionStore, selected = NavigationRoute.HOME) }

        clickItem(text = "navigation_system")
        assertEquals(expected = listOf<NavKey>(Screen.Configs), actual = router.backStack.toList())

        clickItem(text = "navigation_design")
        assertEquals(expected = listOf<NavKey>(Screen.Configs, Screen.DesignColors), actual = router.backStack.toList())
    }

    /** Verifies that each system section item opens its screen on top of the back stack. */
    @Test
    fun systemSectionItemsOpenTheirScreens() = runUITest {
        setUI { Navigation(sessionStore = sessionStore, selected = NavigationRoute.CONFIG) }
        val screens = mapOf(
            "navigation_nfc" to Screen.NFC,
            "navigation_camera" to Screen.Camera,
            "navigation_device_file" to Screen.DeviceFiles,
            "navigation_audio" to Screen.Audio,
            "navigation_push" to Screen.Push,
            "navigation_config" to Screen.Configs,
            "navigation_translation" to Screen.Translations,
        )

        val opened = mutableListOf<NavKey>()
        screens.forEach { [text, screen] ->
            clickItem(text = text)
            opened.add(element = screen)

            assertEquals(expected = opened, actual = router.backStack.toList(), message = text)
        }
    }
}
