package com.app.builder.domain.gateway.building

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.account.Account
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class BuildingUseCasesTest: TestCase() {

    /** Verifies that upserting a building makes it observable both individually and in the building list. */
    @Test
    fun crudBuilding() = runUnitTest {
        val buildingUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .buildingUseCases

        assertTrue(actual = buildingUseCases.observeBuildings().firstOrNull().orEmpty().isEmpty())
        buildingUseCases.upsertBuilding(building = FakeData.building)
        assertEquals(expected = listOf(element = FakeData.building), actual = buildingUseCases.observeBuildings().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.building, actual = buildingUseCases.observeBuilding(uuid = FakeData.building.uuid).firstOrNull())
    }

    /** Verifies that the building list includes the deleted buildings. */
    @Test
    fun filterBuildings() = runUnitTest {
        val buildingUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .buildingUseCases
        val deletedBuilding = FakeData.building.copy(uuid = uuid(), deletedAt = now())

        buildingUseCases.upsertBuilding(building = FakeData.building)
        buildingUseCases.upsertBuilding(building = deletedBuilding)

        assertEquals(expected = setOf(FakeData.building, deletedBuilding), actual = buildingUseCases.observeBuildings().firstOrNull().orEmpty().toSet())
    }

    /**
     * Builds the account of [FakeData.user] granted the given building actions.
     *
     * @param actions The scope each building action is granted in.
     * @return The account.
     */
    private fun buildingAccount(vararg actions: Pair<PermissionAction, PermissionScope>): Account =
        FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to actions.toMap()))

    /**
     * Stores [FakeData.building], linked to [FakeData.user], and another building that is not, as the admin.
     *
     * @return The building that is not linked to [FakeData.user].
     */
    private suspend fun storeLinkedAndOtherBuilding(): Building {
        val admin = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases
        val other = FakeData.building.copy(uuid = uuid(), name = "Other")
        listOf(FakeData.building, other).forEach { admin.buildingUseCases.upsertBuilding(building = it) }
        admin.buildingUserUseCases.upsertBuildingUser(buildingUser = BuildingUser(buildingUuid = FakeData.building.uuid, userUuid = FakeData.user.uuid))
        return other
    }

    /** Verifies that a user granted to read its own buildings observes only the buildings linked to it. */
    @Test
    fun readOwnBuildings() = runUnitTest {
        val other = storeLinkedAndOtherBuilding()
        val buildingUseCases = dependency.get()
            .getUserDependency(account = buildingAccount(PermissionAction.READ to PermissionScope.MINE))
            .useCases
            .buildingUseCases

        assertEquals(expected = listOf(element = FakeData.building), actual = buildingUseCases.observeBuildings().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.building, actual = buildingUseCases.observeBuilding(uuid = FakeData.building.uuid).firstOrNull())
        assertNull(actual = buildingUseCases.observeBuilding(uuid = other.uuid).firstOrNull())
    }

    /** Verifies that a building stops being observed by a user that reads its own buildings once its link to the user is deleted. */
    @Test
    fun deletedLinkIsNotOwn() = runUnitTest {
        storeLinkedAndOtherBuilding()
        val admin = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases
        val buildingUseCases = dependency.get()
            .getUserDependency(account = buildingAccount(PermissionAction.READ to PermissionScope.MINE))
            .useCases
            .buildingUseCases

        admin.buildingUserUseCases.upsertBuildingUser(buildingUser = BuildingUser(buildingUuid = FakeData.building.uuid, userUuid = FakeData.user.uuid, deletedAt = now()))

        assertTrue(actual = buildingUseCases.observeBuildings().firstOrNull().orEmpty().isEmpty())
        assertEquals(expected = false, actual = buildingUseCases.observeBuildingMine(uuid = FakeData.building.uuid).firstOrNull())
    }

    /** Verifies that a building is told to be the user's own only while it is linked to the user. */
    @Test
    fun observeBuildingMine() = runUnitTest {
        val other = storeLinkedAndOtherBuilding()
        val buildingUseCases = dependency.get()
            .getUserDependency(account = buildingAccount(PermissionAction.READ to PermissionScope.ALL))
            .useCases
            .buildingUseCases

        assertEquals(expected = true, actual = buildingUseCases.observeBuildingMine(uuid = FakeData.building.uuid).firstOrNull())
        assertEquals(expected = false, actual = buildingUseCases.observeBuildingMine(uuid = other.uuid).firstOrNull())
    }

    /** Verifies that a building created by a user that reads its own buildings is linked to that user, so that the user observes it. */
    @Test
    fun createLinksTheBuildingToAUserReadingItsOwn() = runUnitTest {
        val buildingUseCases = dependency.get()
            .getUserDependency(account = buildingAccount(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.ALL))
            .useCases
            .buildingUseCases

        buildingUseCases.upsertBuilding(building = FakeData.building)

        assertEquals(expected = listOf(element = FakeData.building), actual = buildingUseCases.observeBuildings().firstOrNull().orEmpty())
        assertEquals(expected = true, actual = buildingUseCases.observeBuildingMine(uuid = FakeData.building.uuid).firstOrNull())
        val linked = dependency.get().database.buildingUserQueries.getLinkedBuildingUuids(userUuid = FakeData.user.uuid).awaitAsList()
        assertEquals(expected = listOf(element = FakeData.building.uuid), actual = linked)
    }

    /** Verifies that a building created by a user that reads every building is not linked to that user. */
    @Test
    fun createDoesNotLinkTheBuildingToAUserReadingEvery() = runUnitTest {
        val buildingUseCases = dependency.get()
            .getUserDependency(account = buildingAccount(PermissionAction.READ to PermissionScope.ALL, PermissionAction.CREATE to PermissionScope.ALL))
            .useCases
            .buildingUseCases

        buildingUseCases.upsertBuilding(building = FakeData.building)

        assertEquals(expected = listOf(element = FakeData.building), actual = buildingUseCases.observeBuildings().firstOrNull().orEmpty())
        assertEquals(expected = false, actual = buildingUseCases.observeBuildingMine(uuid = FakeData.building.uuid).firstOrNull())
    }

    /** Verifies that a user granted to edit and delete its own buildings changes and deletes a building linked to it, and not one that is not. */
    @Test
    fun editAndDeleteOwnBuildings() = runUnitTest {
        val other = storeLinkedAndOtherBuilding()
        val account = buildingAccount(PermissionAction.READ to PermissionScope.ALL, PermissionAction.EDIT to PermissionScope.MINE, PermissionAction.DELETE to PermissionScope.MINE)
        val buildingUseCases = dependency.get().getUserDependency(account = account).useCases.buildingUseCases

        buildingUseCases.upsertBuilding(building = FakeData.building.copy(name = "Renamed"))
        buildingUseCases.upsertBuilding(building = other.copy(name = "Renamed"))
        assertEquals(expected = "Renamed", actual = buildingUseCases.observeBuilding(uuid = FakeData.building.uuid).firstOrNull()?.name)
        assertEquals(expected = other, actual = buildingUseCases.observeBuilding(uuid = other.uuid).firstOrNull())

        val deletedAt = now()
        buildingUseCases.upsertBuilding(building = FakeData.building.copy(deletedAt = deletedAt))
        buildingUseCases.upsertBuilding(building = other.copy(deletedAt = deletedAt))
        buildingUseCases.upsertBuilding(building = FakeData.building.copy(uuid = uuid()))
        assertEquals(expected = deletedAt, actual = buildingUseCases.observeBuilding(uuid = FakeData.building.uuid).firstOrNull()?.deletedAt)
        assertEquals(expected = other, actual = buildingUseCases.observeBuilding(uuid = other.uuid).firstOrNull())
        assertEquals(expected = 2, actual = buildingUseCases.observeBuildings().firstOrNull().orEmpty().size)
    }

    /** Verifies that a user granted to read buildings alone creates, changes and deletes none. */
    @Test
    fun readOnly() = runUnitTest {
        storeLinkedAndOtherBuilding()
        val buildingUseCases = dependency.get()
            .getUserDependency(account = buildingAccount(PermissionAction.READ to PermissionScope.ALL))
            .useCases
            .buildingUseCases

        buildingUseCases.upsertBuilding(building = FakeData.building.copy(name = "Renamed"))
        buildingUseCases.upsertBuilding(building = FakeData.building.copy(deletedAt = now()))
        buildingUseCases.upsertBuilding(building = FakeData.building.copy(uuid = uuid()))

        assertEquals(expected = FakeData.building, actual = buildingUseCases.observeBuilding(uuid = FakeData.building.uuid).firstOrNull())
        assertEquals(expected = 2, actual = buildingUseCases.observeBuildings().firstOrNull().orEmpty().size)
    }

    /** Verifies that the buildings a user can link things to are the ones linked to it when it links only its own, every building when it links any, and none without the link action. */
    @Test
    fun linkableBuildingsFollowTheLinkScope() = runUnitTest {
        val other = storeLinkedAndOtherBuilding()
        val read = PermissionAction.READ to PermissionScope.ALL

        listOf(
            buildingAccount(read, PermissionAction.LINK to PermissionScope.MINE) to setOf(element = FakeData.building),
            buildingAccount(read, PermissionAction.LINK to PermissionScope.ALL) to setOf(FakeData.building, other),
            buildingAccount(read) to emptySet(),
        ).forEach { [account, linkable] ->
            val buildingUseCases = dependency.get()
                .getUserDependency(account = account)
                .useCases
                .buildingUseCases

            assertEquals(expected = linkable, actual = buildingUseCases.observeLinkableBuildings().firstOrNull().orEmpty().toSet(), message = "${account.permissions}")
        }
    }
}
