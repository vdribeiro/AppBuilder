package com.app.builder.ui.navigation.building

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.building.Building
import com.app.builder.domain.building.Building.Property
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.building.BuildingItem
import com.app.builder.ui.navigation.Screen

class BuildingListScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** A live building, modified in 2020. */
    private val alpha = Building(
        modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
        name = "Alpha",
        description = "first",
    )

    /** A live building, modified in 2021. */
    private val beta = Building(
        modifiedAt = Instant.parse(input = "2021-06-01T00:00:00Z"),
        name = "Beta",
        description = "second",
        address = "Avenida dos Aliados",
    )

    /** A deleted building, modified in 2019 and deleted in 2021, which the list never shows. */
    private val gamma = Building(
        modifiedAt = Instant.parse(input = "2019-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
        name = "Gamma",
        description = "third",
    )

    /** Every [Property] name, so every property is searchable and visible unless a test narrows it. */
    private val allProperties = Property.entries.map { it.name }

    /**
     * Seeds [alpha], [beta] and [gamma], saves [preferences] as the building preferences, and waits for the store to list [count] buildings.
     *
     * @param preferences The action bar data the store filters and sorts with.
     * @param count The number of buildings the store is expected to list.
     * @return The state listing them.
     */
    private suspend fun listedState(preferences: ActionBarFile.Data, count: Int): BuildingListScreenState {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.buildingUseCases.upsertBuilding(building = alpha)
        authenticatedUseCases.buildingUseCases.upsertBuilding(building = beta)
        authenticatedUseCases.buildingUseCases.upsertBuilding(building = gamma)
        AppFile.buildingPreferences.save { preferences }

        val store = store {
            BuildingListScreenStore(
                state = BuildingListScreenState(),
                router = router,
                buildingUseCases = authenticatedUseCases.buildingUseCases,
                buildingEquipmentUseCases = authenticatedUseCases.buildingEquipmentUseCases,
                buildingMaterialUseCases = authenticatedUseCases.buildingMaterialUseCases,
                buildingUserUseCases = authenticatedUseCases.buildingUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        return store.stateFlow.first { it.buildings.size == count }
    }

    /**
     * Lists the buildings of [listedState].
     *
     * @param preferences The action bar data the store filters and sorts with.
     * @param count The number of buildings the store is expected to list.
     * @return The listed [BuildingItem]s, in display order.
     */
    private suspend fun listedBuildings(preferences: ActionBarFile.Data, count: Int): List<BuildingItem> = listedState(preferences = preferences, count = count).buildings

    /**
     * Lists the buildings matching [search] within [searchableProperties].
     *
     * @param search The search text.
     * @param searchableProperties The property names to search within.
     * @return The titles of the matching buildings.
     */
    private suspend fun search(search: String, vararg searchableProperties: Property): List<String?> = listedBuildings(
        preferences = ActionBarFile.Data(
            search = search,
            searchableProperties = searchableProperties.map { it.name },
            visibleProperties = allProperties,
        ),
        count = 1
    ).map { it.building.name }

    /**
     * Lists every building sorted by [sortProperty].
     *
     * @param sortProperty The property name to sort by.
     * @param sortAscending Whether to sort in ascending order.
     * @return The titles of the buildings, in display order.
     */
    private suspend fun sort(sortProperty: String, sortAscending: Boolean): List<String?> = listedBuildings(
        preferences = ActionBarFile.Data(
            sortProperty = sortProperty,
            sortAscending = sortAscending,
            visibleProperties = allProperties,
        ),
        count = 2
    ).map { it.building.name }

    /** Verifies that a search matches the building's name, ignoring case. */
    @Test
    fun searchMatchesName() = runUnitTest {
        assertEquals(expected = listOf("Alpha"), actual = search(search = "ALP", Property.NAME))
    }

    /** Verifies that a search matches the building's description. */
    @Test
    fun searchMatchesDescription() = runUnitTest {
        assertEquals(expected = listOf("Beta"), actual = search(search = "second", Property.DESCRIPTION))
    }

    /** Verifies that a search matches the building's modification time. */
    @Test
    fun searchMatchesModifiedAt() = runUnitTest {
        assertEquals(expected = listOf("Alpha"), actual = search(search = "2020", Property.MODIFIED_AT))
    }

    /** Verifies that the search matches the address. */
    @Test
    fun searchMatchesAddress() = runUnitTest {
        assertEquals(expected = listOf("Beta"), actual = search(search = "aliados", Property.ADDRESS))
    }

    /** Verifies that a property the search does not support never matches, leaving the supported ones to decide. */
    @Test
    fun searchIgnoresUnsupportedProperties() = runUnitTest {
        assertEquals(expected = listOf("Beta"), actual = search(search = "Beta", Property.COORDINATES, Property.NAME))
    }

    /** Verifies that buildings are sorted by modification time in both directions. */
    @Test
    fun sortByModifiedAt() = runUnitTest {
        assertEquals(expected = listOf("Alpha", "Beta"), actual = sort(sortProperty = Property.MODIFIED_AT.name, sortAscending = true))
        assertEquals(expected = listOf("Beta", "Alpha"), actual = sort(sortProperty = Property.MODIFIED_AT.name, sortAscending = false))
    }

    /** Verifies that buildings are sorted by name. */
    @Test
    fun sortByName() = runUnitTest {
        assertEquals(expected = listOf("Beta", "Alpha"), actual = sort(sortProperty = Property.NAME.name, sortAscending = false))
    }

    /** Verifies that buildings are sorted by description. */
    @Test
    fun sortByDescription() = runUnitTest {
        assertEquals(expected = listOf("Alpha", "Beta"), actual = sort(sortProperty = Property.DESCRIPTION.name, sortAscending = true))
    }

    /** Verifies that a property the sort does not support lists every building without sorting them. */
    @Test
    fun sortIgnoresUnsupportedProperties() = runUnitTest {
        assertEquals(expected = setOf("Alpha", "Beta"), actual = sort(sortProperty = "UNKNOWN", sortAscending = true).toSet())
    }

    /** Verifies that only the visible properties are reported, ignoring unknown names, while the listed buildings stay whole. */
    @Test
    fun visiblePropertiesAreReported() = runUnitTest {
        val state = listedState(preferences = ActionBarFile.Data(visibleProperties = listOf("UNKNOWN", Property.NAME.name, Property.ADDRESS.name)), count = 2)

        assertEquals(expected = setOf(Property.NAME, Property.ADDRESS), actual = state.visibleProperties)
        assertEquals(expected = setOf(alpha.description, beta.description), actual = state.buildings.map { it.building.description }.toSet())
    }

    /** Verifies that deleted buildings are not listed. */
    @Test
    fun deletedBuildingsAreLeftOut() = runUnitTest {
        val items = listedBuildings(preferences = ActionBarFile.Data(visibleProperties = allProperties), count = 2)

        assertEquals(expected = setOf("Alpha", "Beta"), actual = items.map { it.building.name }.toSet())
    }

    /** Verifies that the building of the detail screen in the back stack is reported as the selected building. */
    @Test
    fun selectedBuildingIsReported() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        router.navigate(screen = Screen.BuildingList)
        router.navigate(screen = Screen.BuildingDetail(uuid = alpha.uuid.toString()))

        val store = store {
            BuildingListScreenStore(
                state = BuildingListScreenState(),
                router = router,
                buildingUseCases = authenticatedUseCases.buildingUseCases,
                buildingEquipmentUseCases = authenticatedUseCases.buildingEquipmentUseCases,
                buildingMaterialUseCases = authenticatedUseCases.buildingMaterialUseCases,
                buildingUserUseCases = authenticatedUseCases.buildingUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        val state = store.stateFlow.first { it.selectedBuildingUuid != null }

        assertEquals(expected = alpha.uuid.toString(), actual = state.selectedBuildingUuid)
    }

    /** Verifies that showing only the items of the current user lists the buildings linked to that user alone. */
    @Test
    fun showMineListsTheLinkedBuildings() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.buildingUserUseCases.upsertBuildingUser(buildingUser = BuildingUser(buildingUuid = beta.uuid, userUuid = FakeData.adminUser.uuid))

        val buildings = listedBuildings(preferences = ActionBarFile.Data(showMine = true, visibleProperties = allProperties), count = 1)

        assertEquals(expected = listOf(element = beta), actual = buildings.map { it.building })
    }
}
