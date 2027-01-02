package com.app.builder.ui.navigation.equipment

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.equipment.Equipment
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.count
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class EquipmentListScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, equipments = true) }
    }

    /** Verifies that the equipment list displays a seeded equipment and that tapping its card navigates to its detail screen. */
    @Test
    fun equipmentScreen() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)

        // The list store only emits once EquipmentPreferences holds data, and it is the filters store that seeds that file, so it has to be wired up as the provider does.
        val properties = Equipment.Property.entries.map { it.name }.toPersistentList()
        val defaults = ActionBarFile.Data(
            search = "",
            sortProperty = Equipment.Property.MODIFIED_AT.name,
            sortAscending = false,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }
        val filtersStore = store {
            FiltersStore(
                state = FiltersState(visibleProperties = properties, searchableProperties = properties),
                actionBarFile = AppFile.equipmentPreferences,
                defaults = defaults
            )
        }
        val equipmentListScreenStore = store {
            EquipmentListScreenStore(
                state = EquipmentListScreenState(),
                router = router,
                equipmentUseCases = authenticatedUseCases.equipmentUseCases,
                buildingEquipmentUseCases = authenticatedUseCases.buildingEquipmentUseCases,
                equipmentUserUseCases = authenticatedUseCases.equipmentUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }

        setUI {
            EquipmentListScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = equipmentListScreenStore
            )
        }

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { equipmentListScreenStore.state.equipments.size == 1 }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithText(text = "navigation_equipment").assertIsSelected()

        onNodeWithTag(testTag = "equipment_list").assertIsDisplayed()
        onNodeWithTag(testTag = "equipment_list").count(count = 1)

        onNodeWithTag(testTag = "equipment_row_0").assertIsDisplayed().performClick()
        val equipmentDetailScreen = Screen.EquipmentDetail(uuid = equipmentListScreenStore.state.equipments.first().equipment.uuid.toString())
        assertEquals(expected = listOf(equipmentDetailScreen), actual = router.backStack.toList())
        waitUntil { equipmentListScreenStore.state.openEquipmentUuid == equipmentListScreenStore.state.equipments.first().equipment.uuid.toString() }
    }

    /** Verifies that the selected equipment follows the equipment detail screen in the backstack, however it got there. */
    @Test
    fun selectionFollowsDetailScreen() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val otherEquipment = FakeData.equipment.copy(uuid = uuid(), name = "Other")
        authenticatedUseCases.equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)
        authenticatedUseCases.equipmentUseCases.upsertEquipment(equipment = otherEquipment)

        // The list store only emits once EquipmentPreferences holds data, and it is the filters store that seeds that file, so it has to be wired up as the provider does.
        val properties = Equipment.Property.entries.map { it.name }.toPersistentList()
        val defaults = ActionBarFile.Data(
            search = "",
            sortProperty = Equipment.Property.MODIFIED_AT.name,
            sortAscending = false,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }
        val filtersStore = store {
            FiltersStore(
                state = FiltersState(visibleProperties = properties, searchableProperties = properties),
                actionBarFile = AppFile.equipmentPreferences,
                defaults = defaults
            )
        }
        val equipmentListScreenStore = store {
            EquipmentListScreenStore(
                state = EquipmentListScreenState(),
                router = router,
                equipmentUseCases = authenticatedUseCases.equipmentUseCases,
                buildingEquipmentUseCases = authenticatedUseCases.buildingEquipmentUseCases,
                equipmentUserUseCases = authenticatedUseCases.equipmentUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }

        setUI {
            EquipmentListScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = equipmentListScreenStore
            )
        }
        waitUntil { equipmentListScreenStore.state.equipments.size == 2 }
        fun selectedUuids() = equipmentListScreenStore.state.let { state -> state.equipments.map { it.equipment.uuid.toString() }.filter { it == state.openEquipmentUuid } }

        router.navigate(screen = Screen.EquipmentList)
        router.navigate(screen = Screen.EquipmentDetail(uuid = otherEquipment.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherEquipment.uuid.toString()) }

        router.navigate(screen = Screen.EquipmentDetail(uuid = FakeData.equipment.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(FakeData.equipment.uuid.toString()) }

        router.navigate(screen = Screen.EquipmentDetail(uuid = uuid().toString(), new = true), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }

        router.navigate(screen = Screen.EquipmentDetail(uuid = otherEquipment.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherEquipment.uuid.toString()) }
        router.back()
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }
    }

    /** Verifies that the add action opens the detail screen of a new equipment without storing it. */
    @Test
    fun addEquipment() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val properties = Equipment.Property.entries.map { it.name }.toPersistentList()
        val defaults = ActionBarFile.Data(
            search = "",
            sortProperty = Equipment.Property.MODIFIED_AT.name,
            sortAscending = false,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }
        val filtersStore = store {
            FiltersStore(
                state = FiltersState(visibleProperties = properties, searchableProperties = properties),
                actionBarFile = AppFile.equipmentPreferences,
                defaults = defaults
            )
        }
        val equipmentListScreenStore = store {
            EquipmentListScreenStore(
                state = EquipmentListScreenState(),
                router = router,
                equipmentUseCases = authenticatedUseCases.equipmentUseCases,
                buildingEquipmentUseCases = authenticatedUseCases.buildingEquipmentUseCases,
                equipmentUserUseCases = authenticatedUseCases.equipmentUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }

        setUI {
            EquipmentListScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = equipmentListScreenStore
            )
        }

        onNodeWithTag(testTag = "action_add").assertIsDisplayed().performClick()
        waitUntil { router.backStack.isNotEmpty() }

        val screen = assertIs<Screen.EquipmentDetail>(value = router.backStack.single())
        assertTrue(actual = screen.new)
        assertTrue(actual = authenticatedUseCases.equipmentUseCases.observeEquipments().first().isEmpty())
    }
}
