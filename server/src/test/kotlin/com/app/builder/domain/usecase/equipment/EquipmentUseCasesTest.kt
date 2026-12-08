package com.app.builder.domain.usecase.equipment

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.firstOrNull
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.update
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.EquipmentTable
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class EquipmentUseCasesTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(pushSocket = true) }
    }

    /** Verifies that upserting an equipment makes it retrievable and triggers a notification for the users that can read equipments. */
    @Test
    fun crudEquipments() = runServerTest {
        val equipmentUseCases = dependency.get()
            .useCases
            .equipmentUseCases
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases
        val lastSyncUtc = now() - 1.days

        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).firstOrNull().orEmpty().isEmpty())
        assertTrue(actual = equipmentUseCases.getEquipments(lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())
        assertEquals(expected = Outcome.Success(data = Unit), actual = equipmentUseCases.upsertEquipment(equipment = FakeData.equipment))
        assertEquals(expected = listOf(element = FakeData.equipment), actual = equipmentUseCases.getEquipments(lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped())
        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).firstOrNull().orEmpty().isNotEmpty())
    }

    /** Verifies that fetching a single equipment returns it, and null for an unknown UUID. */
    @Test
    fun getEquipment() = runServerTest {
        val equipmentUseCases = dependency.get()
            .useCases
            .equipmentUseCases

        assertEquals(expected = Outcome.Success(data = Unit), actual = equipmentUseCases.upsertEquipment(equipment = FakeData.equipment))
        assertEquals(expected = FakeData.equipment, actual = equipmentUseCases.getEquipment(uuid = FakeData.equipment.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = equipmentUseCases.getEquipment(uuid = uuid()))
    }

    /** Verifies that when the database fails, its reads and writes report [Outcome.Error] rather than an empty list, a missing equipment or a refused write. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val equipmentUseCases = dependency.get()
            .useCases
            .equipmentUseCases
        database.get().reset()

        listOf(
            "getEquipments" to equipmentUseCases.getEquipments(lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize),
            "getEquipment" to equipmentUseCases.getEquipment(uuid = FakeData.equipment.uuid),
            "upsertEquipment" to equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }

    /** Verifies that a stored equipment with an unknown status is left out of the equipment list and reported as not found. */
    @Test
    fun unknownStoredStatusIsSkipped() = runServerTest {
        val equipmentUseCases = dependency.get()
            .useCases
            .equipmentUseCases
        assertEquals(expected = Outcome.Success(data = Unit), actual = equipmentUseCases.upsertEquipment(equipment = FakeData.equipment))

        database.get().safeTransaction {
            EquipmentTable.update(where = { EquipmentTable.uuid eq FakeData.equipment.uuid }) { it[EquipmentTable.status] = "UNKNOWN" }
        }.getOrThrow()

        assertEquals(expected = Outcome.NotFound, actual = equipmentUseCases.getEquipment(uuid = FakeData.equipment.uuid))
        assertTrue(actual = equipmentUseCases.getEquipments(lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())
    }
}
