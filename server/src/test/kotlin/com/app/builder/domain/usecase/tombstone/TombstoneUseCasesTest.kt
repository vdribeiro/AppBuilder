package com.app.builder.domain.usecase.tombstone

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.role.Role
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class TombstoneUseCasesTest: TestCase() {

    /** Verifies that purging deletes the deleted rows the server stored before the given time, and keeps live rows and rows deleted after it. */
    @Test
    fun purgeKeepsLiveAndRecentRows() = runServerTest {
        val useCases = dependency.get().useCases
        val live = FakeData.task.copy(uuid = uuid())
        val old = FakeData.task.copy(uuid = uuid(), deletedAt = now())
        assertIs<Outcome.Success<Unit>>(value = useCases.taskUseCases.upsertTask(task = live))
        assertIs<Outcome.Success<Unit>>(value = useCases.taskUseCases.upsertTask(task = old))
        it.scheduler.advanceTimeBy(delayTime = 10.minutes)
        val recent = FakeData.task.copy(uuid = uuid(), modifiedAt = now(), deletedAt = now())
        assertIs<Outcome.Success<Unit>>(value = useCases.taskUseCases.upsertTask(task = recent))

        assertEquals(expected = Outcome.Success(data = 1), actual = useCases.tombstoneUseCases.purgeTombstones(before = now() - 1.minutes))

        assertEquals(expected = Outcome.NotFound, actual = useCases.taskUseCases.getTask(uuid = old.uuid))
        assertIs<Outcome.Success<*>>(value = useCases.taskUseCases.getTask(uuid = live.uuid))
        assertIs<Outcome.Success<*>>(value = useCases.taskUseCases.getTask(uuid = recent.uuid))
    }

    /** Verifies that purging covers every synced entity. */
    @Test
    fun purgeCoversEverySyncedEntity() = runServerTest {
        val useCases = dependency.get().useCases
        val deletedAt = now()
        val deletedUser = seedUser(registrationForm = FakeData.registrationForm(username = "deleted_user", permissions = emptyMap())).user.copy(modifiedAt = now(), deletedAt = deletedAt)

        listOf(
            useCases.userUseCases.upsertUser(user = deletedUser),
            useCases.taskUseCases.upsertTask(task = FakeData.task.copy(deletedAt = deletedAt)),
            useCases.timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch.copy(deletedAt = deletedAt)),
            useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = FakeData.deviceLocation.copy(deletedAt = deletedAt)),
            useCases.buildingUseCases.upsertBuilding(building = FakeData.building.copy(deletedAt = deletedAt)),
            useCases.equipmentUseCases.upsertEquipment(equipment = FakeData.equipment.copy(deletedAt = deletedAt)),
            useCases.materialUseCases.upsertMaterial(material = FakeData.material.copy(deletedAt = deletedAt)),
            useCases.buildingEquipmentUseCases.upsertBuildingEquipment(buildingEquipment = FakeData.buildingEquipment.copy(deletedAt = deletedAt)),
            useCases.buildingMaterialUseCases.upsertBuildingMaterial(buildingMaterial = FakeData.buildingMaterial.copy(deletedAt = deletedAt)),
            useCases.buildingUserUseCases.upsertBuildingUser(buildingUser = FakeData.buildingUser.copy(deletedAt = deletedAt)),
            useCases.equipmentUserUseCases.upsertEquipmentUser(equipmentUser = FakeData.equipmentUser.copy(deletedAt = deletedAt)),
            useCases.roleUseCases.upsertRole(role = Role(name = "Deleted", deletedAt = deletedAt))
        ).forEach { assertIs<Outcome.Success<Unit>>(value = it) }

        assertEquals(expected = Outcome.Success(data = 12), actual = useCases.tombstoneUseCases.purgeTombstones(before = now() + 1.minutes))
        assertEquals(expected = Outcome.Success(data = 0), actual = useCases.tombstoneUseCases.purgeTombstones(before = now() + 1.minutes))
    }

    /** Verifies that purging a deleted user also deletes its account, so the user can no longer log in. */
    @Test
    fun purgeDeletesTheAccountOfAPurgedUser() = runServerTest {
        val useCases = dependency.get().useCases
        val authentication = seedUser(registrationForm = FakeData.registrationForm(username = "purged_user", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly)))
        assertIs<Outcome.Success<Unit>>(value = useCases.userUseCases.upsertUser(user = authentication.user.copy(modifiedAt = now(), deletedAt = now())))

        assertEquals(expected = Outcome.Success(data = 1), actual = useCases.tombstoneUseCases.purgeTombstones(before = now() + 1.minutes))

        assertEquals(expected = Outcome.NotFound, actual = useCases.userUseCases.getUser(uuid = authentication.user.uuid))
        assertEquals(expected = Outcome.NotFound, actual = useCases.accountUseCases.getAccount(userUuid = authentication.user.uuid))
    }

    /** Verifies that purging periodically keeps a deleted row until it is older than the tombstone retention, then purges it on a later pass. */
    @Test
    fun purgePeriodically() = runServerTest {
        ServerConfigs.set { configs -> configs.copy(tombstoneRetention = 60_000L, tombstonePurgeInterval = 1_000L) }
        val useCases = dependency.get().useCases
        val deleted = FakeData.task.copy(uuid = uuid(), deletedAt = now())
        assertIs<Outcome.Success<Unit>>(value = useCases.taskUseCases.upsertTask(task = deleted))

        val purging = CoroutineScope(context = it).launch { useCases.tombstoneUseCases.purgePeriodically() }
        assertIs<Outcome.Success<*>>(value = useCases.taskUseCases.getTask(uuid = deleted.uuid))

        awaitUntil {
            it.scheduler.advanceTimeBy(delayTime = 1.seconds)
            useCases.taskUseCases.getTask(uuid = deleted.uuid) == Outcome.NotFound
        }
        assertTrue(actual = now() >= deleted.deletedAt!! + 1.minutes)
        purging.cancelAndJoin()
    }

    /** Verifies that when the database fails, purging reports [Outcome.Error]. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val useCases = dependency.get().useCases
        database.get().reset()

        assertEquals(expected = Outcome.Error, actual = useCases.tombstoneUseCases.purgeTombstones(before = now()))
    }
}
