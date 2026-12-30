package com.app.builder.domain.usecase.tombstone

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import io.ktor.utils.io.ByteReadChannel
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.security.hash
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.file.FileStorage
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.role.Role
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData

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
            useCases.roleUseCases.upsertRole(role = Role(name = "Deleted", deletedAt = deletedAt)),
            useCases.fileUseCases.upsertFile(file = FileMetadata(name = "Deleted", deletedAt = deletedAt, userUuid = FakeData.user.uuid))
        ).forEach { assertIs<Outcome.Success<Unit>>(value = it) }

        assertEquals(expected = Outcome.Success(data = 13), actual = useCases.tombstoneUseCases.purgeTombstones(before = now() + 1.minutes))
        assertEquals(expected = Outcome.Success(data = 0), actual = useCases.tombstoneUseCases.purgeTombstones(before = now() + 1.minutes))
    }

    /** Verifies that purging a deleted file also deletes its content, and leaves a file that is not deleted with its content. */
    @Test
    fun purgeDeletesTheContentOfAPurgedFile() = runServerTest {
        val useCases = dependency.get().useCases
        val live = FileMetadata(name = "live.txt", checksum = hash(content = "content"), userUuid = FakeData.user.uuid)
        val deleted = FileMetadata(name = "deleted.txt", checksum = hash(content = "content"), deletedAt = now(), userUuid = FakeData.user.uuid)
        listOf(live, deleted).forEach {
            useCases.fileUseCases.upsertFile(file = it).successData()
            useCases.fileUseCases.uploadContent(uuid = it.uuid, content = ByteReadChannel(text = "content")).successData()
        }

        assertEquals(expected = Outcome.Success(data = 1), actual = useCases.tombstoneUseCases.purgeTombstones(before = now() + 1.minutes))

        assertEquals(expected = Outcome.NotFound, actual = useCases.fileUseCases.getFile(uuid = deleted.uuid))
        assertNull(actual = fileStorage.read(uuid = deleted.uuid))
        assertIs<Outcome.Success<*>>(value = useCases.fileUseCases.getFile(uuid = live.uuid))
        assertNotNull(actual = fileStorage.read(uuid = live.uuid))
    }

    /** Verifies that a deleted file whose content can't be deleted is kept, so a later purge tries again. */
    @Test
    fun purgeKeepsAFileWhoseContentIsNotDeleted() = runServerTest {
        val fileUseCases = dependency.get().useCases.fileUseCases
        val deleted = FileMetadata(name = "deleted.txt", deletedAt = now(), userUuid = FakeData.user.uuid)
        fileUseCases.upsertFile(file = deleted).successData()
        val failingStorage = object: FileStorage by fileStorage {
            override suspend fun delete(uuid: Uuid): Boolean = false
        }

        assertEquals(expected = Outcome.Success(data = 0), actual = TombstoneGateway(database = database.get(), fileStorage = failingStorage).purgeTombstones(before = now() + 1.minutes))
        assertIs<Outcome.Success<*>>(value = fileUseCases.getFile(uuid = deleted.uuid))

        assertEquals(expected = Outcome.Success(data = 1), actual = dependency.get().useCases.tombstoneUseCases.purgeTombstones(before = now() + 1.minutes))
        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.getFile(uuid = deleted.uuid))
    }

    /** Verifies that a deleted file that lost its content in a purge but kept its row has no size once restored, and that its content can be uploaded again. */
    @Test
    fun restoredFileWithoutContentIsUploadedAgain() = runServerTest {
        val fileUseCases = dependency.get().useCases.fileUseCases
        val file = FileMetadata(name = "deleted.txt", checksum = hash(content = "content"), userUuid = FakeData.user.uuid)
        fileUseCases.upsertFile(file = file).successData()
        fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "content")).successData()
        fileUseCases.upsertFile(file = file.copy(deletedAt = now())).successData()
        val failingStorage = object: FileStorage by fileStorage {
            override suspend fun delete(uuid: Uuid): Boolean {
                fileStorage.delete(uuid = uuid)
                return false
            }
        }
        assertEquals(expected = Outcome.Success(data = 0), actual = TombstoneGateway(database = database.get(), fileStorage = failingStorage).purgeTombstones(before = now() + 1.minutes))

        fileUseCases.upsertFile(file = file).successData()
        assertNull(actual = fileUseCases.getFile(uuid = file.uuid).successData().size)
        assertEquals(expected = 7L, actual = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "content")).successData().size)
        assertNotNull(actual = fileStorage.read(uuid = file.uuid))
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
