package com.app.builder.ui.navigation.equipment

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipment.Equipment.Property
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.navigation.Screen

class EquipmentListScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** A live equipment, modified in 2020. */
    private val alpha = Equipment(
        modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
        name = "Alpha",
        description = "first",
    )

    /** A live equipment, modified in 2021. */
    private val beta = Equipment(
        modifiedAt = Instant.parse(input = "2021-06-01T00:00:00Z"),
        name = "Beta",
        description = "second",
    )

    /** A deleted equipment, modified in 2019 and deleted in 2021, which the list never shows. */
    private val gamma = Equipment(
        modifiedAt = Instant.parse(input = "2019-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
        name = "Gamma",
        description = "third",
    )

    /** Every [Property] name, so every property is searchable and visible unless a test narrows it. */
    private val allProperties = Property.entries.map { it.name }

    /**
     * Seeds [alpha], [beta] and [gamma], saves [preferences] as the equipment preferences, and waits for the store to list [count] equipments.
     *
     * @param preferences The action bar data the store filters and sorts with.
     * @param count The number of equipments the store is expected to list.
     * @return The state listing them.
     */
    private suspend fun listedState(preferences: ActionBarFile.Data, count: Int): EquipmentListScreenState {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.equipmentUseCases.upsertEquipment(equipment = alpha)
        authenticatedUseCases.equipmentUseCases.upsertEquipment(equipment = beta)
        authenticatedUseCases.equipmentUseCases.upsertEquipment(equipment = gamma)
        AppFile.equipmentPreferences.save { preferences }

        val store = store {
            EquipmentListScreenStore(
                state = EquipmentListScreenState(),
                router = router,
                equipmentUseCases = authenticatedUseCases.equipmentUseCases,
                buildingEquipmentUseCases = authenticatedUseCases.buildingEquipmentUseCases,
                equipmentUserUseCases = authenticatedUseCases.equipmentUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        return store.stateFlow.first { it.equipments.size == count }
    }

    /**
     * Lists the equipments of [listedState].
     *
     * @param preferences The action bar data the store filters and sorts with.
     * @param count The number of equipments the store is expected to list.
     * @return The listed [EquipmentItem]s, in display order.
     */
    private suspend fun listedEquipments(preferences: ActionBarFile.Data, count: Int): List<EquipmentItem> = listedState(preferences = preferences, count = count).equipments

    /**
     * Lists the equipments matching [search] within [searchableProperties].
     *
     * @param search The search text.
     * @param searchableProperties The property names to search within.
     * @return The titles of the matching equipments.
     */
    private suspend fun search(search: String, vararg searchableProperties: Property): List<String?> = listedEquipments(
        preferences = ActionBarFile.Data(
            search = search,
            searchableProperties = searchableProperties.map { it.name },
            visibleProperties = allProperties,
        ),
        count = 1
    ).map { it.equipment.name }

    /**
     * Lists every equipment sorted by [sortProperty].
     *
     * @param sortProperty The property name to sort by.
     * @param sortAscending Whether to sort in ascending order.
     * @return The titles of the equipments, in display order.
     */
    private suspend fun sort(sortProperty: String, sortAscending: Boolean): List<String?> = listedEquipments(
        preferences = ActionBarFile.Data(
            sortProperty = sortProperty,
            sortAscending = sortAscending,
            visibleProperties = allProperties,
        ),
        count = 2
    ).map { it.equipment.name }

    /** Verifies that a search matches the equipment's name, ignoring case. */
    @Test
    fun searchMatchesName() = runUnitTest {
        assertEquals(expected = listOf("Alpha"), actual = search(search = "ALP", Property.NAME))
    }

    /** Verifies that a search matches the equipment's description. */
    @Test
    fun searchMatchesDescription() = runUnitTest {
        assertEquals(expected = listOf("Beta"), actual = search(search = "second", Property.DESCRIPTION))
    }

    /** Verifies that a search matches the equipment's modification time. */
    @Test
    fun searchMatchesModifiedAt() = runUnitTest {
        assertEquals(expected = listOf("Alpha"), actual = search(search = "2020", Property.MODIFIED_AT))
    }

    /** Verifies that a property the search does not support never matches, leaving the supported ones to decide. */
    @Test
    fun searchIgnoresUnsupportedProperties() = runUnitTest {
        assertEquals(expected = listOf("Beta"), actual = search(search = "Beta", Property.STATUS, Property.NAME))
    }

    /** Verifies that equipments are sorted by modification time in both directions. */
    @Test
    fun sortByModifiedAt() = runUnitTest {
        assertEquals(expected = listOf("Alpha", "Beta"), actual = sort(sortProperty = Property.MODIFIED_AT.name, sortAscending = true))
        assertEquals(expected = listOf("Beta", "Alpha"), actual = sort(sortProperty = Property.MODIFIED_AT.name, sortAscending = false))
    }

    /** Verifies that equipments are sorted by name. */
    @Test
    fun sortByName() = runUnitTest {
        assertEquals(expected = listOf("Beta", "Alpha"), actual = sort(sortProperty = Property.NAME.name, sortAscending = false))
    }

    /** Verifies that equipments are sorted by description. */
    @Test
    fun sortByDescription() = runUnitTest {
        assertEquals(expected = listOf("Alpha", "Beta"), actual = sort(sortProperty = Property.DESCRIPTION.name, sortAscending = true))
    }

    /** Verifies that a property the sort does not support lists every equipment without sorting them. */
    @Test
    fun sortIgnoresUnsupportedProperties() = runUnitTest {
        assertEquals(expected = setOf("Alpha", "Beta"), actual = sort(sortProperty = Property.STATUS.name, sortAscending = true).toSet())
    }

    /** Verifies that only the visible properties are reported, ignoring unknown names, while the listed equipments stay whole. */
    @Test
    fun visiblePropertiesAreReported() = runUnitTest {
        val state = listedState(preferences = ActionBarFile.Data(visibleProperties = listOf("UNKNOWN", Property.NAME.name, Property.STATUS.name)), count = 2)

        assertEquals(expected = setOf(Property.NAME, Property.STATUS), actual = state.visibleProperties)
        assertEquals(expected = setOf(alpha.description, beta.description), actual = state.equipments.map { it.equipment.description }.toSet())
    }

    /** Verifies that deleted equipments are not listed. */
    @Test
    fun deletedEquipmentsAreLeftOut() = runUnitTest {
        val items = listedEquipments(preferences = ActionBarFile.Data(visibleProperties = allProperties), count = 2)

        assertEquals(expected = setOf("Alpha", "Beta"), actual = items.map { it.equipment.name }.toSet())
    }

    /** Verifies that the equipment of the detail screen in the back stack is reported as the selected equipment. */
    @Test
    fun selectedEquipmentIsReported() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        router.navigate(screen = Screen.EquipmentList)
        router.navigate(screen = Screen.EquipmentDetail(uuid = alpha.uuid.toString()))

        val store = store {
            EquipmentListScreenStore(
                state = EquipmentListScreenState(),
                router = router,
                equipmentUseCases = authenticatedUseCases.equipmentUseCases,
                buildingEquipmentUseCases = authenticatedUseCases.buildingEquipmentUseCases,
                equipmentUserUseCases = authenticatedUseCases.equipmentUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        val state = store.stateFlow.first { it.selectedEquipmentUuid != null }

        assertEquals(expected = alpha.uuid.toString(), actual = state.selectedEquipmentUuid)
    }
}
