package com.app.builder.domain.gateway.role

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
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RoleRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.roles = listOf(FakeData.role)
    }

    /** Verifies that executing a roles sync job succeeds, records the last sync timestamp, and populates the role list. */
    @Test
    fun executeSyncRoles() = runUnitTest {
        val roleUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .roleUseCases
        val roleRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .roleRepository
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.ROLES_LAST_SYNC_UTC))
        assertTrue(actual = roleUseCases.observeRoles().firstOrNull().orEmpty().isEmpty())

        val jobResult = roleRepository.executeSyncRoles(job = Job(userUuid = Uuid.NIL, entityType = EntityType.ROLE, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.ROLES_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = FakeData.role), actual = roleUseCases.observeRoles().firstOrNull().orEmpty())
    }

    /** Verifies that executing a roles sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncRolesOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val roleRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .roleRepository

        val jobResult = roleRepository.executeSyncRoles(job = Job(userUuid = Uuid.NIL, entityType = EntityType.ROLE, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that executing an upsert role job fails without a payload and succeeds once the role is encoded into it. */
    @Test
    fun executeUpsertRole() = runUnitTest {
        val roleUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .roleUseCases
        val roleRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .roleRepository

        assertNull(actual = roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())

        val role = FakeData.role.copy(name = "Posted Name")
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.ROLE, type = Job.Type.POST)
        assertTrue(actual = roleRepository.executeUpsertRole(job = job) is JobResult.Error)

        val jobResult = roleRepository.executeUpsertRole(job = job.copy(payload = encode(value = role)))
        assertTrue(actual = jobResult is JobResult.Success)

        assertEquals(expected = role, actual = roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert role job fails when the http client flag is disabled. */
    @Test
    fun executeUpsertRoleOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val roleRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .roleRepository

        val job = Job(
            userUuid = Uuid.NIL,
            entityType = EntityType.ROLE,
            type = Job.Type.POST,
            payload = encode(value = FakeData.role)
        )
        val jobResult = roleRepository.executeUpsertRole(job = job)
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** An account without any permission. */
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

    /** Verifies that requesting a role list sync and a single role sync queues a get job for each. */
    @Test
    fun syncRolesQueuesGetJobs() = runUnitTest {
        val roleRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .roleRepository

        roleRepository.syncRoles()
        roleRepository.syncRole(uuid = FakeData.role.uuid)

        val jobs = queuedJobs().filter { it.entityType == EntityType.ROLE && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.role.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that an account without any permission observes the roles, queues their syncs and runs every sync job. */
    @Test
    fun readNeedsNoPermission() = runUnitTest {
        dependency.get().database.roleQueries.upsertRole(Role = FakeData.role.copy(name = "Local", modifiedAt = FakeData.role.modifiedAt - 1.hours).toRoleSchema())
        val userDependency = dependency.get().getUserDependency(account = unauthorizedAccount)
        val roleUseCases = userDependency.useCases.roleUseCases
        val roleRepository = userDependency.repositories.roleRepository

        assertEquals(expected = listOf(element = "Local"), actual = roleUseCases.observeRoles().firstOrNull().orEmpty().map { it.name })
        assertEquals(expected = "Local", actual = roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull()?.name)

        roleRepository.syncRoles()
        roleRepository.syncRole(uuid = FakeData.role.uuid)
        val jobs = queuedJobs().filter { it.entityType == EntityType.ROLE && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.role.uuid), actual = jobs.map { it.entityUuid }.toSet())

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.role.uuid, entityType = EntityType.ROLE, type = Job.Type.GET)
        assertTrue(actual = roleRepository.executeSyncRole(job = job) is JobResult.Success)
        assertTrue(actual = roleRepository.executeSyncRoles(job = job.copy(entityUuid = null)) is JobResult.Success)
        assertEquals(expected = listOf(element = FakeData.role), actual = roleUseCases.observeRoles().firstOrNull().orEmpty())
    }

    /** Verifies that an account that reads accounts without editing them saves no role, queues no upsert and fails the upsert job. */
    @Test
    fun upsertNeedsAccountEdit() = runUnitTest {
        val readOnlyAccount = FakeData.account.copy(permissions = mapOf(PermissionType.ACCOUNT to PermissionType.ACCOUNT.readOnly))
        val userDependency = dependency.get().getUserDependency(account = readOnlyAccount)
        val roleRepository = userDependency.repositories.roleRepository

        roleRepository.upsertRole(role = FakeData.role)
        assertNull(actual = userDependency.useCases.roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())
        assertTrue(actual = queuedJobs().none { it.type == Job.Type.POST })

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.ROLE, type = Job.Type.POST, payload = encode(value = FakeData.role))
        assertTrue(actual = roleRepository.executeUpsertRole(job = job) is JobResult.Error)
        assertNull(actual = userDependency.useCases.roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())
    }

    /** Verifies that an account granted only the edit action on accounts saves a role, queues its upsert and runs the upsert job. */
    @Test
    fun upsertWithAccountEdit() = runUnitTest {
        val editor = FakeData.account.copy(permissions = mapOf(PermissionType.ACCOUNT to mapOf(PermissionAction.EDIT to PermissionScope.ALL)))
        val userDependency = dependency.get().getUserDependency(account = editor)
        val roleRepository = userDependency.repositories.roleRepository

        roleRepository.upsertRole(role = FakeData.role)
        assertEquals(expected = FakeData.role, actual = userDependency.useCases.roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())
        val queued = queuedJobs().single { it.entityType == EntityType.ROLE && it.type == Job.Type.POST }
        assertEquals(expected = FakeData.role.uuid, actual = queued.entityUuid)

        val posted = FakeData.role.copy(modifiedAt = FakeData.role.modifiedAt + 1.hours, name = "Posted Name")
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.ROLE, type = Job.Type.POST, payload = encode(value = posted))
        assertTrue(actual = roleRepository.executeUpsertRole(job = job) is JobResult.Success)
        assertEquals(expected = posted, actual = userDependency.useCases.roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())
    }

    /** Verifies that a roles sync keeps a local role that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncRolesResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val roleUseCases = userDependency.useCases.roleUseCases
        val roleRepository = userDependency.repositories.roleRepository
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.ROLE, type = Job.Type.GET)

        val newer = FakeData.role.copy(modifiedAt = FakeData.role.modifiedAt + 1.hours, name = "Local")
        roleUseCases.upsertRole(role = newer)
        assertTrue(actual = roleRepository.executeSyncRoles(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())

        val older = FakeData.role.copy(modifiedAt = FakeData.role.modifiedAt - 1.hours, name = "Local")
        roleUseCases.upsertRole(role = older)
        assertTrue(actual = roleRepository.executeSyncRoles(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.role, actual = roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())
    }

    /** Verifies that a single role sync keeps a local role that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncRoleResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val roleUseCases = userDependency.useCases.roleUseCases
        val roleRepository = userDependency.repositories.roleRepository
        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.role.uuid, entityType = EntityType.ROLE, type = Job.Type.GET)

        val newer = FakeData.role.copy(modifiedAt = FakeData.role.modifiedAt + 1.hours, name = "Local")
        roleUseCases.upsertRole(role = newer)
        assertTrue(actual = roleRepository.executeSyncRole(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())

        val older = FakeData.role.copy(modifiedAt = FakeData.role.modifiedAt - 1.hours, name = "Local")
        roleUseCases.upsertRole(role = older)
        assertTrue(actual = roleRepository.executeSyncRole(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.role, actual = roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())
    }

    /** Verifies that a single role sync job without an entity UUID fails. */
    @Test
    fun executeSyncRoleWithoutEntityUuid() = runUnitTest {
        val roleRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .roleRepository

        val jobResult = roleRepository.executeSyncRole(job = Job(userUuid = Uuid.NIL, entityType = EntityType.ROLE, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that a roles sync whose watermark is older than the tombstone retention runs a full sync, keeping the received role and deleting the local roles it didn't receive, deleted ones included. */
    @Test
    fun executeSyncRolesWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val roleRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .roleRepository
        val roleDao = dependency.get().database.roleQueries
        val removed = FakeData.role.copy(uuid = uuid())
        val purged = FakeData.role.copy(uuid = uuid(), deletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days)
        listOf(FakeData.role, removed, purged).forEach { roleDao.upsertRole(Role = it.toRoleSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.ROLES_LAST_SYNC_UTC) to expired) }

        val jobResult = roleRepository.executeSyncRoles(job = Job(userUuid = Uuid.NIL, entityType = EntityType.ROLE, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = setOf(element = FakeData.role.uuid), actual = roleDao.getRoleUuids().awaitAsList().toSet())
    }
}
