package com.app.builder.domain.gateway.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RegistryRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.registries = listOf(FakeData.registry)
    }

    /** Verifies that syncing registries queues a GET job for a user allowed to read them. */
    @Test
    fun syncRegistries() = runUnitTest {
        val registryRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .registryRepository
        val jobDao = dependency.get()
            .database
            .jobQueries

        registryRepository.syncRegistries()
        val jobs = jobDao.getJobsByState(states = Job.State.entries).awaitAsList()

        assertNotNull(actual = jobs.find { it.entityType == EntityType.REGISTRY && it.type == Job.Type.GET && it.userUuid == FakeData.adminUser.uuid })
    }

    /** Verifies that syncing registries queues a get job for a user without read permission on them, for its own registries. */
    @Test
    fun syncRegistriesWithoutPermission() = runUnitTest {
        val registryRepository = dependency.get()
            .getUserDependency(account = FakeData.account)
            .repositories
            .registryRepository
        val jobDao = dependency.get()
            .database
            .jobQueries

        registryRepository.syncRegistries()
        val jobs = jobDao.getJobsByState(states = Job.State.entries).awaitAsList()

        assertNotNull(actual = jobs.find { it.entityType == EntityType.REGISTRY && it.type == Job.Type.GET && it.userUuid == FakeData.user.uuid })
    }

    /** Verifies that executing a registries sync job succeeds, records the last sync timestamp, and stores the fetched registries. */
    @Test
    fun executeSyncRegistries() = runUnitTest {
        val registryRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .registryRepository
        val registryDao = dependency.get()
            .database
            .registryQueries
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.REGISTRIES_LAST_SYNC_UTC))
        assertTrue(actual = registryDao.getRegistries(canReadUsers = false, currentUserUuid = FakeData.adminUser.uuid).awaitAsList().isEmpty())

        val jobResult = registryRepository.executeSyncRegistries(job = Job(userUuid = Uuid.NIL, entityType = EntityType.REGISTRY, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.REGISTRIES_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = FakeData.registry), actual = registryDao.getRegistries(canReadUsers = false, currentUserUuid = FakeData.adminUser.uuid, mapper = ::toRegistryEntry).awaitAsList().map { it.registry })
    }

    /** Verifies that a user granted to read its own registries syncs with its own watermark and observes only its own registries. */
    @Test
    fun executeSyncOwnRegistries() = runUnitTest {
        val ownRegistry = FakeData.registry.copy(requestUuid = uuid(), userUuid = FakeData.user.uuid)
        mockServer.registries = listOf(FakeData.registry, ownRegistry)
        val userDependency = dependency.get().getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.REGISTRY to mapOf(PermissionAction.READ to PermissionScope.MINE))))
        val registryRepository = userDependency.repositories.registryRepository
        val registryUseCases = userDependency.useCases.registryUseCases

        val jobResult = registryRepository.executeSyncRegistries(job = Job(userUuid = Uuid.NIL, entityType = EntityType.REGISTRY, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.OWN_REGISTRIES_LAST_SYNC_UTC, userUuid = FakeData.user.uuid))
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.REGISTRIES_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = ownRegistry.requestUuid), actual = registryUseCases.observeRegistries().firstOrNull().orEmpty().map { it.registry.requestUuid })
        assertNotNull(actual = registryUseCases.observeRegistry(uuid = ownRegistry.requestUuid).firstOrNull())
        assertNull(actual = registryUseCases.observeRegistry(uuid = FakeData.registry.requestUuid).firstOrNull())
    }

    /** Verifies that a user without read permission on registries fails the sync job and observes no registries, its own included. */
    @Test
    fun executeSyncRegistriesWithoutPermission() = runUnitTest {
        val ownRegistry = FakeData.registry.copy(requestUuid = uuid(), userUuid = FakeData.user.uuid)
        mockServer.registries = listOf(FakeData.registry, ownRegistry)
        val admin = dependency.get().getUserDependency(account = FakeData.adminAccount).repositories.registryRepository
        assertTrue(actual = admin.executeSyncRegistries(job = Job(userUuid = Uuid.NIL, entityType = EntityType.REGISTRY, type = Job.Type.GET)) is JobResult.Success)
        val userDependency = dependency.get().getUserDependency(account = FakeData.account)
        val registryUseCases = userDependency.useCases.registryUseCases

        val jobResult = userDependency.repositories.registryRepository.executeSyncRegistries(job = Job(userUuid = Uuid.NIL, entityType = EntityType.REGISTRY, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)

        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.OWN_REGISTRIES_LAST_SYNC_UTC, userUuid = FakeData.user.uuid))
        assertTrue(actual = registryUseCases.observeRegistries().firstOrNull().orEmpty().isEmpty())
        assertNull(actual = registryUseCases.observeRegistry(uuid = ownRegistry.requestUuid).firstOrNull())
    }

    /** Verifies that executing a registries sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncRegistriesOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val registryRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .registryRepository

        val jobResult = registryRepository.executeSyncRegistries(job = Job(userUuid = Uuid.NIL, entityType = EntityType.REGISTRY, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.REGISTRIES_LAST_SYNC_UTC))
    }
}
