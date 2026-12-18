package com.app.builder.domain.gateway.equipment

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.gateway.equipmentuser.toEquipmentUserSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class EquipmentRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.equipments = listOf(FakeData.equipment)
    }

    /** Verifies that executing a equipments sync job succeeds, records the last sync timestamp, and populates the equipment list. */
    @Test
    fun executeSyncEquipments() = runUnitTest {
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .equipmentUseCases
        val equipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentRepository
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.EQUIPMENTS_LAST_SYNC_UTC))
        assertTrue(actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty().isEmpty())

        val jobResult = equipmentRepository.executeSyncEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.EQUIPMENTS_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = FakeData.equipment), actual = equipmentUseCases.observeEquipments().firstOrNull().orEmpty())
    }

    /** Verifies that executing a equipments sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncEquipmentsOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val equipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentRepository

        val jobResult = equipmentRepository.executeSyncEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that executing an upsert equipment job fails without a payload and succeeds once the equipment is encoded into it. */
    @Test
    fun executeUpsertEquipment() = runUnitTest {
        val equipmentUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .equipmentUseCases
        val equipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentRepository

        assertNull(actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())

        val equipment = FakeData.equipment.copy(name = "Posted Name")
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT, type = Job.Type.POST)
        assertTrue(actual = equipmentRepository.executeUpsertEquipment(job = job) is JobResult.Error)

        val jobResult = equipmentRepository.executeUpsertEquipment(job = job.copy(payload = encode(value = equipment)))
        assertTrue(actual = jobResult is JobResult.Success)

        assertEquals(expected = equipment, actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert equipment job fails when the http client flag is disabled. */
    @Test
    fun executeUpsertEquipmentOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val equipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentRepository

        val job = Job(
            userUuid = Uuid.NIL,
            entityType = EntityType.EQUIPMENT,
            type = Job.Type.POST,
            payload = encode(value = FakeData.equipment)
        )
        val jobResult = equipmentRepository.executeUpsertEquipment(job = job)
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** An account without any permission, so every equipment operation is refused. */
    private val unauthorizedAccount: Account = FakeData.account.copy(permissions = emptyMap())

    /**
     * Lists the jobs queued in the scheduler, in every state.
     *
     * @return The queued jobs, oldest first.
     */
    private suspend fun queuedJobs(): List<database.Job> = dependency.get()
        .database
        .jobQueries
        .getJobsByState(states = Job.State.entries)
        .awaitAsList()

    /** Verifies that requesting an equipment list sync and a single equipment sync queues a get job for each. */
    @Test
    fun syncEquipmentsQueuesGetJobs() = runUnitTest {
        val equipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentRepository

        equipmentRepository.syncEquipments()
        equipmentRepository.syncEquipment(uuid = FakeData.equipment.uuid)

        val jobs = queuedJobs().filter { it.entityType == EntityType.EQUIPMENT && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.equipment.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that a user without read permission observes no equipments, queues no sync and fails every sync job. */
    @Test
    fun withoutReadPermission() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = unauthorizedAccount)
        val equipmentUseCases = userDependency.useCases.equipmentUseCases
        val equipmentRepository = userDependency.repositories.equipmentRepository

        assertEquals(expected = emptyList(), actual = equipmentUseCases.observeEquipments().firstOrNull())
        assertNull(actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())

        equipmentRepository.syncEquipments()
        equipmentRepository.syncEquipment(uuid = FakeData.equipment.uuid)
        assertTrue(actual = queuedJobs().isEmpty())

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.equipment.uuid, entityType = EntityType.EQUIPMENT, type = Job.Type.GET)
        assertTrue(actual = equipmentRepository.executeSyncEquipments(job = job) is JobResult.Error)
        assertTrue(actual = equipmentRepository.executeSyncEquipment(job = job) is JobResult.Error)
    }

    /** Verifies that a equipments sync keeps a local equipment that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncEquipmentsResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val equipmentUseCases = userDependency.useCases.equipmentUseCases
        val equipmentRepository = userDependency.repositories.equipmentRepository
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT, type = Job.Type.GET)

        val newer = FakeData.equipment.copy(modifiedAt = FakeData.equipment.modifiedAt + 1.hours, name = "Local")
        equipmentUseCases.upsertEquipment(equipment = newer)
        assertTrue(actual = equipmentRepository.executeSyncEquipments(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())

        val older = FakeData.equipment.copy(modifiedAt = FakeData.equipment.modifiedAt - 1.hours, name = "Local")
        equipmentUseCases.upsertEquipment(equipment = older)
        assertTrue(actual = equipmentRepository.executeSyncEquipments(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.equipment, actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())
    }

    /** Verifies that a single equipment sync keeps a local equipment that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncEquipmentResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val equipmentUseCases = userDependency.useCases.equipmentUseCases
        val equipmentRepository = userDependency.repositories.equipmentRepository
        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.equipment.uuid, entityType = EntityType.EQUIPMENT, type = Job.Type.GET)

        val newer = FakeData.equipment.copy(modifiedAt = FakeData.equipment.modifiedAt + 1.hours, name = "Local")
        equipmentUseCases.upsertEquipment(equipment = newer)
        assertTrue(actual = equipmentRepository.executeSyncEquipment(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())

        val older = FakeData.equipment.copy(modifiedAt = FakeData.equipment.modifiedAt - 1.hours, name = "Local")
        equipmentUseCases.upsertEquipment(equipment = older)
        assertTrue(actual = equipmentRepository.executeSyncEquipment(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.equipment, actual = equipmentUseCases.observeEquipment(uuid = FakeData.equipment.uuid).firstOrNull())
    }

    /** Verifies that a single equipment sync job without an entity UUID fails. */
    @Test
    fun executeSyncEquipmentWithoutEntityUuid() = runUnitTest {
        val equipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentRepository

        val jobResult = equipmentRepository.executeSyncEquipment(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that a equipments sync whose watermark is older than the tombstone retention runs a full sync, keeping the received equipment and deleting the local equipments it didn't receive, deleted ones included. */
    @Test
    fun executeSyncEquipmentsWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val equipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentRepository
        val equipmentDao = dependency.get().database.equipmentQueries
        val removed = FakeData.equipment.copy(uuid = uuid())
        val purged = FakeData.equipment.copy(uuid = uuid(), deletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days)
        listOf(FakeData.equipment, removed, purged).forEach { equipmentDao.upsertEquipment(Equipment = it.toEquipmentSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.EQUIPMENTS_LAST_SYNC_UTC) to expired) }

        val jobResult = equipmentRepository.executeSyncEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = setOf(element = FakeData.equipment.uuid), actual = equipmentDao.getEquipmentUuids().awaitAsList().toSet())
    }

    /** Verifies that a user granted to read its own equipments syncs with its own watermark, and that the synced equipments it is not linked to stay hidden from it. */
    @Test
    fun executeSyncOwnEquipments() = runUnitTest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.READ to PermissionScope.MINE)))
        val userDependency = dependency.get().getUserDependency(account = account)

        val jobResult = userDependency.repositories.equipmentRepository.executeSyncEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.OWN_EQUIPMENTS_LAST_SYNC_UTC, userUuid = FakeData.user.uuid))
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.EQUIPMENTS_LAST_SYNC_UTC))
        assertTrue(actual = userDependency.useCases.equipmentUseCases.observeEquipments().firstOrNull().orEmpty().isEmpty())

        dependency.get().database.equipmentUserQueries.upsertEquipmentUser(EquipmentUser = FakeData.equipmentUser.toEquipmentUserSchema())
        assertEquals(expected = listOf(element = FakeData.equipment), actual = userDependency.useCases.equipmentUseCases.observeEquipments().firstOrNull().orEmpty())
    }

    /** Verifies that a full sync of the own equipments, run after an expired watermark, deletes the linked equipments it didn't receive and keeps the ones that are not linked to the user. */
    @Test
    fun executeSyncOwnEquipmentsWithExpiredWatermarkKeepsOtherEquipments() = runUnitTest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.READ to PermissionScope.MINE)))
        val equipmentRepository = dependency.get().getUserDependency(account = account).repositories.equipmentRepository
        val equipmentDao = dependency.get().database.equipmentQueries
        val ownRemoved = FakeData.equipment.copy(uuid = uuid())
        val notLinked = FakeData.equipment.copy(uuid = uuid())
        listOf(ownRemoved, notLinked).forEach { equipmentDao.upsertEquipment(Equipment = it.toEquipmentSchema()) }
        dependency.get().database.equipmentUserQueries.upsertEquipmentUser(EquipmentUser = EquipmentUser(equipmentUuid = ownRemoved.uuid, userUuid = FakeData.user.uuid).toEquipmentUserSchema())
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.OWN_EQUIPMENTS_LAST_SYNC_UTC, userUuid = FakeData.user.uuid) to expired) }

        val jobResult = equipmentRepository.executeSyncEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = setOf(FakeData.equipment.uuid, notLinked.uuid), actual = equipmentDao.getEquipmentUuids().awaitAsList().toSet())
    }

    /** Verifies that an upsert job succeeds for a user granted any of the create, edit and delete actions on equipments, in any scope, and fails for a user granted none of them. */
    @Test
    fun executeUpsertEquipmentNeedsAWriteAction() = runUnitTest {
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT, type = Job.Type.POST, payload = encode(value = FakeData.equipment))
        suspend fun repository(actions: Map<PermissionAction, PermissionScope>) = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.EQUIPMENT to actions)))
            .repositories
            .equipmentRepository

        assertTrue(actual = repository(actions = mapOf(PermissionAction.EDIT to PermissionScope.MINE)).executeUpsertEquipment(job = job) is JobResult.Success)
        assertTrue(actual = repository(actions = mapOf(PermissionAction.CREATE to PermissionScope.ALL)).executeUpsertEquipment(job = job) is JobResult.Success)
        assertTrue(actual = repository(actions = PermissionType.EQUIPMENT.readOnly).executeUpsertEquipment(job = job) is JobResult.Error)
        assertTrue(actual = repository(actions = mapOf(PermissionAction.LINK_USER to PermissionScope.ALL)).executeUpsertEquipment(job = job) is JobResult.Error)
    }
}
