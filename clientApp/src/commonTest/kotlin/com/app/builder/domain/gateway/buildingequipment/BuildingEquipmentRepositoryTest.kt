package com.app.builder.domain.gateway.buildingequipment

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

class BuildingEquipmentRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
        mockServer.buildingEquipments = listOf(FakeData.buildingEquipment)
    }

    /** Verifies that executing a building equipments sync job succeeds, records the last sync timestamp, and stores the building equipments. */
    @Test
    fun executeSyncBuildingEquipments() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        graph.useCases.equipmentUseCases.upsertEquipment(equipment = FakeData.equipment)
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.BUILDING_EQUIPMENTS_LAST_SYNC_UTC))

        val jobResult = graph.repositories.buildingEquipmentRepository.executeSyncBuildingEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.BUILDING_EQUIPMENTS_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = FakeData.equipment), actual = graph.useCases.buildingEquipmentUseCases.observeEquipmentsInBuilding(buildingUuid = FakeData.building.uuid).firstOrNull())
    }

    /** Verifies that executing a single building equipment sync job stores it. */
    @Test
    fun executeSyncBuildingEquipment() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        graph.useCases.buildingUseCases.upsertBuilding(building = FakeData.building)

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.buildingEquipment.uuid, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.GET)
        assertTrue(actual = graph.repositories.buildingEquipmentRepository.executeSyncBuildingEquipment(job = job) is JobResult.Success)

        assertEquals(expected = listOf(element = FakeData.building), actual = graph.useCases.buildingEquipmentUseCases.observeBuildingsOfEquipment(equipmentUuid = FakeData.equipment.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert building equipment job fails without a payload and succeeds once the building equipment is encoded into it. */
    @Test
    fun executeUpsertBuildingEquipment() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val buildingEquipmentRepository = graph.repositories.buildingEquipmentRepository
        val equipment = FakeData.equipment.copy(uuid = Uuid.random())
        val buildingEquipment = FakeData.buildingEquipment.copy(equipmentUuid = equipment.uuid)
        graph.useCases.equipmentUseCases.upsertEquipment(equipment = equipment)

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.POST)
        assertTrue(actual = buildingEquipmentRepository.executeUpsertBuildingEquipment(job = job) is JobResult.Error)

        val jobResult = buildingEquipmentRepository.executeUpsertBuildingEquipment(job = job.copy(payload = encode(value = buildingEquipment)))
        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = listOf(element = equipment), actual = graph.useCases.buildingEquipmentUseCases.observeEquipmentsInBuilding(buildingUuid = FakeData.building.uuid).firstOrNull())
    }

    /** Verifies that executing a building equipments sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncBuildingEquipmentsOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val buildingEquipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .buildingEquipmentRepository

        val jobResult = buildingEquipmentRepository.executeSyncBuildingEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that an account without read permission on buildings is refused every building equipment job, whatever it is granted on the linked entities. */
    @Test
    fun unauthorizedJobsAreRefused() = runUnitTest {
        val buildingEquipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.EQUIPMENT to PermissionType.EQUIPMENT.full)))
            .repositories
            .buildingEquipmentRepository

        listOf(
            buildingEquipmentRepository.executeSyncBuildingEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.GET)),
            buildingEquipmentRepository.executeSyncBuildingEquipment(job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.buildingEquipment.uuid, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.GET)),
            buildingEquipmentRepository.executeUpsertBuildingEquipment(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.POST, payload = encode(value = FakeData.buildingEquipment)))
        ).forEach { assertTrue(actual = it is JobResult.Error) }
    }

    /** Verifies that a building equipments sync whose watermark is older than the tombstone retention runs a full sync, keeping the received building equipment and deleting the local building equipments it didn't receive, deleted ones included. */
    @Test
    fun executeSyncBuildingEquipmentsWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val buildingEquipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .buildingEquipmentRepository
        val buildingEquipmentDao = dependency.get().database.buildingEquipmentQueries
        val removed = FakeData.buildingEquipment.copy(buildingUuid = uuid())
        val purged = FakeData.buildingEquipment.copy(buildingUuid = uuid(), deletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days)
        listOf(FakeData.buildingEquipment, removed, purged).forEach { buildingEquipmentDao.upsertBuildingEquipment(BuildingEquipment = it.toBuildingEquipmentSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.BUILDING_EQUIPMENTS_LAST_SYNC_UTC) to expired) }

        val jobResult = buildingEquipmentRepository.executeSyncBuildingEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = setOf(element = FakeData.buildingEquipment.uuid), actual = buildingEquipmentDao.getBuildingEquipmentUuids().awaitAsList().toSet())
    }

    /** Verifies that requesting a building equipments sync and a single building equipment sync queues a get job for each. */
    @Test
    fun syncBuildingEquipmentsQueuesGetJobs() = runUnitTest {
        ClientFlags.set { it.copy(scheduler = true) }
        val buildingEquipmentRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .buildingEquipmentRepository

        buildingEquipmentRepository.syncBuildingEquipments()
        buildingEquipmentRepository.syncBuildingEquipment(uuid = FakeData.buildingEquipment.uuid)

        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
            .filter { it.entityType == EntityType.BUILDING_EQUIPMENT && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.buildingEquipment.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that an account that reads buildings without the LINK action runs the building equipment sync jobs and is refused the upsert job, which an account granted the action runs. */
    @Test
    fun upsertJobNeedsTheLinkAction() = runUnitTest {
        val post = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.POST, payload = encode(value = FakeData.buildingEquipment))
        val reader = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE))))
            .repositories
            .buildingEquipmentRepository
        assertTrue(actual = reader.executeSyncBuildingEquipments(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_EQUIPMENT, type = Job.Type.GET)) is JobResult.Success)
        assertTrue(actual = reader.executeUpsertBuildingEquipment(job = post) is JobResult.Error)

        val linker = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.LINK to PermissionScope.ALL))))
            .repositories
            .buildingEquipmentRepository
        assertTrue(actual = linker.executeUpsertBuildingEquipment(job = post) is JobResult.Success)
    }
}
