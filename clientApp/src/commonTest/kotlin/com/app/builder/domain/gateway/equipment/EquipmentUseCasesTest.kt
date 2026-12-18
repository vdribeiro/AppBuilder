package com.app.builder.domain.gateway.equipment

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
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class EquipmentUseCasesTest: TestCase() {

    /** Verifies that upserting an equipment makes it observable both individually and in the equipment list. */
    @Test
    fun crudEquipment() = runUnitTest {
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .equipmentUseCases

        assertTrue(actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty().isEmpty())
        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)
        assertEquals(expected = listOf(element = FakeData.equipment), actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.equipment, actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())
    }

    /** Verifies that the equipment list includes the deleted equipments. */
    @Test
    fun filterEquipments() = runUnitTest {
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .equipmentUseCases
        val deletedEquipment = FakeData.equipment.copy(uuid = uuid(), deletedAt = now())

        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)
        equipmentUseCases.upsertEquipment(equipment = deletedEquipment)

        assertEquals(expected = setOf(FakeData.equipment, deletedEquipment), actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty().toSet())
    }

    /**
     * Builds the account of [FakeData.user] granted the given equipment actions.
     *
     * @param actions The scope each equipment action is granted in.
     * @return The account.
     */
    private fun equipmentAccount(vararg actions: Pair<PermissionAction, PermissionScope>): Account =
        FakeData.account.copy(permissions = mapOf(PermissionType.EQUIPMENT to actions.toMap()))

    /**
     * Stores [FakeData.equipment], linked to [FakeData.user], and another equipment that is not, as the admin.
     *
     * @return The equipment that is not linked to [FakeData.user].
     */
    private suspend fun storeLinkedAndOtherEquipment(): Equipment {
        val admin = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases
        val other = FakeData.equipment.copy(uuid = uuid(), name = "Other")
        listOf(FakeData.equipment, other).forEach { admin.equipmentUseCases.upsertEquipment(equipment = it) }
        admin.equipmentUserUseCases.upsertEquipmentUser(equipmentUser = EquipmentUser(equipmentUuid = FakeData.equipment.uuid, userUuid = FakeData.user.uuid))
        return other
    }

    /** Verifies that a user granted to read its own equipments observes only the equipments linked to it. */
    @Test
    fun readOwnEquipments() = runUnitTest {
        val other = storeLinkedAndOtherEquipment()
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = equipmentAccount(PermissionAction.READ to PermissionScope.MINE))
            .useCases
            .equipmentUseCases

        assertEquals(expected = listOf(element = FakeData.equipment), actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.equipment, actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())
        assertNull(actual = equipmentUseCases.observeEquipment(uuid = other.uuid).firstOrNull())
    }

    /** Verifies that an equipment stops being observed by a user that reads its own equipments once its link to the user is deleted. */
    @Test
    fun deletedLinkIsNotOwn() = runUnitTest {
        storeLinkedAndOtherEquipment()
        val admin = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = equipmentAccount(PermissionAction.READ to PermissionScope.MINE))
            .useCases
            .equipmentUseCases

        admin.equipmentUserUseCases.upsertEquipmentUser(equipmentUser = EquipmentUser(equipmentUuid = FakeData.equipment.uuid, userUuid = FakeData.user.uuid, deletedAt = now()))

        assertTrue(actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty().isEmpty())
        assertEquals(expected = false, actual = equipmentUseCases.observeEquipmentMine(uuid = FakeData.equipment.uuid).firstOrNull())
    }

    /** Verifies that an equipment is told to be the user's own only while it is linked to the user. */
    @Test
    fun observeEquipmentMine() = runUnitTest {
        val other = storeLinkedAndOtherEquipment()
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = equipmentAccount(PermissionAction.READ to PermissionScope.ALL))
            .useCases
            .equipmentUseCases

        assertEquals(expected = true, actual = equipmentUseCases.observeEquipmentMine(uuid = FakeData.equipment.uuid).firstOrNull())
        assertEquals(expected = false, actual = equipmentUseCases.observeEquipmentMine(uuid = other.uuid).firstOrNull())
    }

    /** Verifies that an equipment created by a user that reads its own equipments is linked to that user, so that the user observes it. */
    @Test
    fun createLinksTheEquipmentToAUserReadingItsOwn() = runUnitTest {
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = equipmentAccount(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.ALL))
            .useCases
            .equipmentUseCases

        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)

        assertEquals(expected = listOf(element = FakeData.equipment), actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty())
        assertEquals(expected = true, actual = equipmentUseCases.observeEquipmentMine(uuid = FakeData.equipment.uuid).firstOrNull())
        val linked = dependency.get().database.equipmentUserQueries.getLinkedEquipmentUuids(userUuid = FakeData.user.uuid).awaitAsList()
        assertEquals(expected = listOf(element = FakeData.equipment.uuid), actual = linked)
    }

    /** Verifies that an equipment created by a user that reads every equipment is not linked to that user. */
    @Test
    fun createDoesNotLinkTheEquipmentToAUserReadingEvery() = runUnitTest {
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = equipmentAccount(PermissionAction.READ to PermissionScope.ALL, PermissionAction.CREATE to PermissionScope.ALL))
            .useCases
            .equipmentUseCases

        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)

        assertEquals(expected = listOf(element = FakeData.equipment), actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty())
        assertEquals(expected = false, actual = equipmentUseCases.observeEquipmentMine(uuid = FakeData.equipment.uuid).firstOrNull())
    }

    /** Verifies that a user granted to edit and delete its own equipments changes and deletes an equipment linked to it, and not one that is not. */
    @Test
    fun editAndDeleteOwnEquipments() = runUnitTest {
        val other = storeLinkedAndOtherEquipment()
        val account = equipmentAccount(PermissionAction.READ to PermissionScope.ALL, PermissionAction.EDIT to PermissionScope.MINE, PermissionAction.DELETE to PermissionScope.MINE)
        val equipmentUseCases = dependency.get().getUserDependency(account = account).useCases.equipmentUseCases

        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment.copy(name = "Renamed"))
        equipmentUseCases.upsertEquipment(equipment = other.copy(name = "Renamed"))
        assertEquals(expected = "Renamed", actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull()?.name)
        assertEquals(expected = other, actual = equipmentUseCases.observeEquipment(uuid = other.uuid).firstOrNull())

        val deletedAt = now()
        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment.copy(deletedAt = deletedAt))
        equipmentUseCases.upsertEquipment(equipment = other.copy(deletedAt = deletedAt))
        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment.copy(uuid = uuid()))
        assertEquals(expected = deletedAt, actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull()?.deletedAt)
        assertEquals(expected = other, actual = equipmentUseCases.observeEquipment(uuid = other.uuid).firstOrNull())
        assertEquals(expected = 2, actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty().size)
    }

    /** Verifies that a user granted to read equipments alone creates, changes and deletes none. */
    @Test
    fun readOnly() = runUnitTest {
        storeLinkedAndOtherEquipment()
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = equipmentAccount(PermissionAction.READ to PermissionScope.ALL))
            .useCases
            .equipmentUseCases

        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment.copy(name = "Renamed"))
        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment.copy(deletedAt = now()))
        equipmentUseCases.upsertEquipment(equipment = FakeData.equipment.copy(uuid = uuid()))

        assertEquals(expected = FakeData.equipment, actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())
        assertEquals(expected = 2, actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty().size)
    }
}
