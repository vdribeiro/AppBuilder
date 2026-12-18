package com.app.builder.domain.gateway.buildinguser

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

class BuildingUserRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
        mockServer.buildingUsers = listOf(FakeData.buildingUser)
    }

    /** Verifies that executing a building users sync job succeeds, records the last sync timestamp, and stores the building users. */
    @Test
    fun executeSyncBuildingUsers() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        graph.useCases.userUseCases.upsertUser(user = FakeData.user)
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.BUILDING_USERS_LAST_SYNC_UTC))

        val jobResult = graph.repositories.buildingUserRepository.executeSyncBuildingUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_USER, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.BUILDING_USERS_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = FakeData.user), actual = graph.useCases.buildingUserUseCases.observeUsersInBuilding(buildingUuid = FakeData.building.uuid).firstOrNull())
    }

    /** Verifies that executing a single building user sync job stores it. */
    @Test
    fun executeSyncBuildingUser() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        graph.useCases.buildingUseCases.upsertBuilding(building = FakeData.building)

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.buildingUser.uuid, entityType = EntityType.BUILDING_USER, type = Job.Type.GET)
        assertTrue(actual = graph.repositories.buildingUserRepository.executeSyncBuildingUser(job = job) is JobResult.Success)

        assertEquals(expected = listOf(element = FakeData.building), actual = graph.useCases.buildingUserUseCases.observeBuildingsOfUser(userUuid = FakeData.user.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert building user job fails without a payload and succeeds once the building user is encoded into it. */
    @Test
    fun executeUpsertBuildingUser() = runUnitTest {
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val buildingUserRepository = graph.repositories.buildingUserRepository
        graph.useCases.userUseCases.upsertUser(user = FakeData.adminUser)

        val buildingUser = FakeData.buildingUser.copy(userUuid = FakeData.adminUser.uuid)
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_USER, type = Job.Type.POST)
        assertTrue(actual = buildingUserRepository.executeUpsertBuildingUser(job = job) is JobResult.Error)

        val jobResult = buildingUserRepository.executeUpsertBuildingUser(job = job.copy(payload = encode(value = buildingUser)))
        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = listOf(element = FakeData.adminUser), actual = graph.useCases.buildingUserUseCases.observeUsersInBuilding(buildingUuid = FakeData.building.uuid).firstOrNull())
    }

    /** Verifies that executing a building users sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncBuildingUsersOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val buildingUserRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .buildingUserRepository

        val jobResult = buildingUserRepository.executeSyncBuildingUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_USER, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that an account without read permission on buildings is refused every building user job, whatever it is granted on the linked entities. */
    @Test
    fun unauthorizedJobsAreRefused() = runUnitTest {
        val buildingUserRepository = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.USER to PermissionType.USER.full)))
            .repositories
            .buildingUserRepository

        listOf(
            buildingUserRepository.executeSyncBuildingUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_USER, type = Job.Type.GET)),
            buildingUserRepository.executeSyncBuildingUser(job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.buildingUser.uuid, entityType = EntityType.BUILDING_USER, type = Job.Type.GET)),
            buildingUserRepository.executeUpsertBuildingUser(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_USER, type = Job.Type.POST, payload = encode(value = FakeData.buildingUser)))
        ).forEach { assertTrue(actual = it is JobResult.Error) }
    }

    /** Verifies that a building users sync whose watermark is older than the tombstone retention runs a full sync, keeping the received building user and deleting the local building users it didn't receive, deleted ones included. */
    @Test
    fun executeSyncBuildingUsersWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val buildingUserRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .buildingUserRepository
        val buildingUserDao = dependency.get().database.buildingUserQueries
        val removed = FakeData.buildingUser.copy(buildingUuid = uuid())
        val purged = FakeData.buildingUser.copy(buildingUuid = uuid(), deletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days)
        listOf(FakeData.buildingUser, removed, purged).forEach { buildingUserDao.upsertBuildingUser(BuildingUser = it.toBuildingUserSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.BUILDING_USERS_LAST_SYNC_UTC) to expired) }

        val jobResult = buildingUserRepository.executeSyncBuildingUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_USER, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = setOf(element = FakeData.buildingUser.uuid), actual = buildingUserDao.getBuildingUserUuids().awaitAsList().toSet())
    }

    /** Verifies that requesting a building users sync and a single building user sync queues a get job for each. */
    @Test
    fun syncBuildingUsersQueuesGetJobs() = runUnitTest {
        ClientFlags.set { it.copy(scheduler = true) }
        val buildingUserRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .buildingUserRepository

        buildingUserRepository.syncBuildingUsers()
        buildingUserRepository.syncBuildingUser(uuid = FakeData.buildingUser.uuid)

        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
            .filter { it.entityType == EntityType.BUILDING_USER && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.buildingUser.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that an account that reads buildings without the LINK_USER action runs the building user sync jobs and is refused the upsert job, which an account granted the action runs. */
    @Test
    fun upsertJobNeedsTheLinkAction() = runUnitTest {
        val post = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_USER, type = Job.Type.POST, payload = encode(value = FakeData.buildingUser))
        val reader = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE))))
            .repositories
            .buildingUserRepository
        assertTrue(actual = reader.executeSyncBuildingUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.BUILDING_USER, type = Job.Type.GET)) is JobResult.Success)
        assertTrue(actual = reader.executeUpsertBuildingUser(job = post) is JobResult.Error)

        val linker = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.LINK_USER to PermissionScope.ALL))))
            .repositories
            .buildingUserRepository
        assertTrue(actual = linker.executeUpsertBuildingUser(job = post) is JobResult.Success)
    }
}
