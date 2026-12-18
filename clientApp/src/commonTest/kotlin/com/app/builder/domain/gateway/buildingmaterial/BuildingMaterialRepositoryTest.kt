package com.app.builder.domain.gateway.buildingmaterial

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

class BuildingMaterialRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
        mockServer.buildingMaterials = listOf(FakeData.buildingMaterial)
    }

    /** Verifies that executing a building materials sync job succeeds, records the last sync timestamp, and stores the building materials. */
    @Test
    fun executeSyncBuildingMaterials() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        graph.useCases.materialUseCases.upsertMaterial(material = FakeData.material)
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.BUILDING_MATERIALS_LAST_SYNC_UTC))

        val jobResult = graph.repositories.buildingMaterialRepository.executeSyncBuildingMaterials(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.BUILDING_MATERIALS_LAST_SYNC_UTC))
        assertEquals(
            expected = listOf(element = MaterialInBuilding(material = FakeData.material, quantity = FakeData.buildingMaterial.quantity)),
            actual = graph.useCases.buildingMaterialUseCases.observeMaterialsInBuilding(buildingUuid = FakeData.building.uuid).firstOrNull()
        )
    }

    /** Verifies that executing a single building material sync job stores it. */
    @Test
    fun executeSyncBuildingMaterial() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        graph.useCases.buildingUseCases.upsertBuilding(building = FakeData.building)

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.buildingMaterial.uuid, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.GET)
        assertTrue(actual = graph.repositories.buildingMaterialRepository.executeSyncBuildingMaterial(job = job) is JobResult.Success)

        assertEquals(
            expected = listOf(element = BuildingOfMaterial(building = FakeData.building, quantity = FakeData.buildingMaterial.quantity)),
            actual = graph.useCases.buildingMaterialUseCases.observeBuildingsOfMaterial(materialUuid = FakeData.material.uuid).firstOrNull()
        )
    }

    /** Verifies that executing an upsert building material job fails without a payload and succeeds once the building material is encoded into it. */
    @Test
    fun executeUpsertBuildingMaterial() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val buildingMaterialRepository = graph.repositories.buildingMaterialRepository
        graph.useCases.materialUseCases.upsertMaterial(material = FakeData.material)

        val buildingMaterial = FakeData.buildingMaterial.copy(quantity = FakeData.buildingMaterial.quantity + 1)
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.POST)
        assertTrue(actual = buildingMaterialRepository.executeUpsertBuildingMaterial(job = job) is JobResult.Error)

        val jobResult = buildingMaterialRepository.executeUpsertBuildingMaterial(job = job.copy(payload = encode(value = buildingMaterial)))
        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(
            expected = listOf(element = MaterialInBuilding(material = FakeData.material, quantity = buildingMaterial.quantity)),
            actual = graph.useCases.buildingMaterialUseCases.observeMaterialsInBuilding(buildingUuid = FakeData.building.uuid).firstOrNull()
        )
    }

    /** Verifies that executing a building materials sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncBuildingMaterialsOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val buildingMaterialRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .buildingMaterialRepository

        val jobResult = buildingMaterialRepository.executeSyncBuildingMaterials(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that an account without read permission on buildings is refused every building material job, whatever it is granted on the linked entities. */
    @Test
    fun unauthorizedJobsAreRefused() = runUnitTest {
        val buildingMaterialRepository = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.MATERIAL to PermissionType.MATERIAL.full)))
            .repositories
            .buildingMaterialRepository

        listOf(
            buildingMaterialRepository.executeSyncBuildingMaterials(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.GET)),
            buildingMaterialRepository.executeSyncBuildingMaterial(job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.buildingMaterial.uuid, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.GET)),
            buildingMaterialRepository.executeUpsertBuildingMaterial(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.POST, payload = encode(value = FakeData.buildingMaterial)))
        ).forEach { assertTrue(actual = it is JobResult.Error) }
    }

    /** Verifies that a building materials sync whose watermark is older than the tombstone retention runs a full sync, keeping the received building material and deleting the local building materials it didn't receive, deleted ones included. */
    @Test
    fun executeSyncBuildingMaterialsWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val buildingMaterialRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .buildingMaterialRepository
        val buildingMaterialDao = dependency.get().database.buildingMaterialQueries
        val removed = FakeData.buildingMaterial.copy(buildingUuid = uuid())
        val purged = FakeData.buildingMaterial.copy(buildingUuid = uuid(), deletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days)
        listOf(FakeData.buildingMaterial, removed, purged).forEach { buildingMaterialDao.upsertBuildingMaterial(BuildingMaterial = it.toBuildingMaterialSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.BUILDING_MATERIALS_LAST_SYNC_UTC) to expired) }

        val jobResult = buildingMaterialRepository.executeSyncBuildingMaterials(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = setOf(element = FakeData.buildingMaterial.uuid), actual = buildingMaterialDao.getBuildingMaterialUuids().awaitAsList().toSet())
    }

    /** Verifies that requesting a building materials sync and a single building material sync queues a get job for each. */
    @Test
    fun syncBuildingMaterialsQueuesGetJobs() = runUnitTest {
        ClientFlags.set { it.copy(scheduler = true) }
        val buildingMaterialRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .buildingMaterialRepository

        buildingMaterialRepository.syncBuildingMaterials()
        buildingMaterialRepository.syncBuildingMaterial(uuid = FakeData.buildingMaterial.uuid)

        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
            .filter { it.entityType == EntityType.BUILDING_MATERIAL && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.buildingMaterial.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that an account that reads buildings without the LINK action runs the building material sync jobs and is refused the upsert job, which an account granted the action runs. */
    @Test
    fun upsertJobNeedsTheLinkAction() = runUnitTest {
        val post = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.POST, payload = encode(value = FakeData.buildingMaterial))
        val reader = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE))))
            .repositories
            .buildingMaterialRepository
        assertTrue(actual = reader.executeSyncBuildingMaterials(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_MATERIAL, type = Job.Type.GET)) is JobResult.Success)
        assertTrue(actual = reader.executeUpsertBuildingMaterial(job = post) is JobResult.Error)

        val linker = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.LINK to PermissionScope.ALL))))
            .repositories
            .buildingMaterialRepository
        assertTrue(actual = linker.executeUpsertBuildingMaterial(job = post) is JobResult.Success)
    }
}
