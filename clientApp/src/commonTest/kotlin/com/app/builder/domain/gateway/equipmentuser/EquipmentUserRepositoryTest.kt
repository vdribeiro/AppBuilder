package com.app.builder.domain.gateway.equipmentuser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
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
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class EquipmentUserRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
        mockServer.equipmentUsers = listOf(FakeData.equipmentUser)
    }

    /** Verifies that executing an equipment users sync job succeeds, records the last sync timestamp, and stores the equipment users. */
    @Test
    fun executeSyncEquipmentUsers() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        graph.useCases.userUseCases.upsertUser(user = FakeData.user)
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.EQUIPMENT_USERS_LAST_SYNC_UTC))

        val jobResult = graph.repositories.equipmentUserRepository.executeSyncEquipmentUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.EQUIPMENT_USERS_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = FakeData.user), actual = graph.useCases.equipmentUserUseCases.observeUsersOfEquipment(equipmentUuid = FakeData.equipment.uuid).firstOrNull())
    }

    /** Verifies that executing a single equipment user sync job stores it. */
    @Test
    fun executeSyncEquipmentUser() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        graph.useCases.equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.equipmentUser.uuid, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.GET)
        assertTrue(actual = graph.repositories.equipmentUserRepository.executeSyncEquipmentUser(job = job) is JobResult.Success)

        assertEquals(expected = listOf(element = FakeData.equipment), actual = graph.useCases.equipmentUserUseCases.observeEquipmentsOfUser(userUuid = FakeData.user.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert equipment user job fails without a payload and succeeds once the equipment user is encoded into it. */
    @Test
    fun executeUpsertEquipmentUser() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val equipmentUserRepository = graph.repositories.equipmentUserRepository
        graph.useCases.userUseCases.upsertUser(user = FakeData.adminUser)

        val equipmentUser = FakeData.equipmentUser.copy(userUuid = FakeData.adminUser.uuid)
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.POST)
        assertTrue(actual = equipmentUserRepository.executeUpsertEquipmentUser(job = job) is JobResult.Error)

        val jobResult = equipmentUserRepository.executeUpsertEquipmentUser(job = job.copy(payload = encode(value = equipmentUser)))
        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = listOf(element = FakeData.adminUser), actual = graph.useCases.equipmentUserUseCases.observeUsersOfEquipment(equipmentUuid = FakeData.equipment.uuid).firstOrNull())
    }

    /** Verifies that executing an equipment users sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncEquipmentUsersOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val equipmentUserRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentUserRepository

        val jobResult = equipmentUserRepository.executeSyncEquipmentUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that an account without read permission on equipments is refused every equipment user job, whatever it is granted on the linked entities. */
    @Test
    fun unauthorizedJobsAreRefused() = runUnitTest {
        val equipmentUserRepository = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.USER to PermissionType.USER.full)))
            .repositories
            .equipmentUserRepository

        listOf(
            equipmentUserRepository.executeSyncEquipmentUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.GET)),
            equipmentUserRepository.executeSyncEquipmentUser(job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.equipmentUser.uuid, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.GET)),
            equipmentUserRepository.executeUpsertEquipmentUser(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.POST, payload = encode(value = FakeData.equipmentUser)))
        ).forEach { assertTrue(actual = it is JobResult.Error) }
    }

    /** Verifies that a equipment users sync whose watermark is older than the tombstone retention runs a full sync, keeping the received equipment user and deleting the local equipment users it didn't receive, deleted ones included. */
    @Test
    fun executeSyncEquipmentUsersWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val equipmentUserRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentUserRepository
        val equipmentUserDao = dependency.get().database.equipmentUserQueries
        val removed = FakeData.equipmentUser.copy(equipmentUuid = uuid())
        val purged = FakeData.equipmentUser.copy(equipmentUuid = uuid(), deletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days)
        listOf(FakeData.equipmentUser, removed, purged).forEach { equipmentUserDao.upsertEquipmentUser(EquipmentUser = it.toEquipmentUserSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.EQUIPMENT_USERS_LAST_SYNC_UTC) to expired) }

        val jobResult = equipmentUserRepository.executeSyncEquipmentUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = setOf(element = FakeData.equipmentUser.uuid), actual = equipmentUserDao.getEquipmentUserUuids().awaitAsList().toSet())
    }

    /** Verifies that requesting a equipment users sync and a single equipment user sync queues a get job for each. */
    @Test
    fun syncEquipmentUsersQueuesGetJobs() = runUnitTest {
        ClientFlags.set { it.copy(scheduler = true) }
        val equipmentUserRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .equipmentUserRepository

        equipmentUserRepository.syncEquipmentUsers()
        equipmentUserRepository.syncEquipmentUser(uuid = FakeData.equipmentUser.uuid)

        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
            .filter { it.entityType == EntityType.EQUIPMENT_USER && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.equipmentUser.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that an account that reads equipments without the LINK_USER action runs the equipment user sync jobs and is refused the upsert job, which an account granted the action runs. */
    @Test
    fun upsertJobNeedsTheLinkAction() = runUnitTest {
        val post = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.POST, payload = encode(value = FakeData.equipmentUser))
        val reader = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.READ to PermissionScope.MINE))))
            .repositories
            .equipmentUserRepository
        assertTrue(actual = reader.executeSyncEquipmentUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.EQUIPMENT_USER, type = Job.Type.GET)) is JobResult.Success)
        assertTrue(actual = reader.executeUpsertEquipmentUser(job = post) is JobResult.Error)

        val linker = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.LINK_USER to PermissionScope.ALL))))
            .repositories
            .equipmentUserRepository
        assertTrue(actual = linker.executeUpsertEquipmentUser(job = post) is JobResult.Success)
    }
}
