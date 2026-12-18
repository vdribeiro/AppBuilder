package com.app.builder.domain.gateway.user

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
import com.app.builder.domain.gateway.authentication.toUserSchema
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class UserRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.users = listOf(FakeData.adminUser, FakeData.user)
    }

    /** Verifies that executing a users sync job succeeds, records the last sync timestamp, and populates the user list. */
    @Test
    fun executeSyncUsers() = runUnitTest {
        val userUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .userUseCases
        val userRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .userRepository
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.USERS_LAST_SYNC_UTC))
        assertTrue(actual = userUseCases.observeUsers().firstOrNull().orEmpty().isEmpty())

        val jobResult = userRepository.executeSyncUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.USERS_LAST_SYNC_UTC))
        assertEquals(expected = listOf(FakeData.adminUser, FakeData.user), actual = userUseCases.observeUsers().firstOrNull().orEmpty())
    }

    /** Verifies that executing a users sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncUsersOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val userRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .userRepository

        val jobResult = userRepository.executeSyncUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that executing a get-user job fetches the remote user and syncs it into the local database. */
    @Test
    fun executeSyncUser() = runUnitTest {
        val userUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .userUseCases
        val userRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .userRepository

        assertNull(actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())

        val jobResult = userRepository.executeSyncUser(
            job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.adminUser.uuid, entityType = EntityType.USER, type = Job.Type.GET)
        )
        assertTrue(actual = jobResult is JobResult.Success)

        assertEquals(expected = FakeData.adminUser, actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert user job fails without a payload and succeeds once the user is encoded into it. */
    @Test
    fun executeUpsertUser() = runUnitTest {
        val userUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .userUseCases
        val userRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .userRepository

        assertNull(actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())

        val user = FakeData.adminUser.copy(name = "Posted Name")
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.POST)
        assertTrue(actual = userRepository.executeUpsertUser(job = job) is JobResult.Error)

        val jobResult = userRepository.executeUpsertUser(job = job.copy(payload = encode(value = user)))
        assertTrue(actual = jobResult is JobResult.Success)

        assertEquals(expected = user, actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert user job fails when the http client flag is disabled. */
    @Test
    fun executeUpsertUserOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val userRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .userRepository

        val job = Job(
            userUuid = Uuid.NIL,
            entityType = EntityType.USER,
            type = Job.Type.POST,
            payload = encode(value = FakeData.adminUser)
        )
        val jobResult = userRepository.executeUpsertUser(job = job)
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** An account without any permission, limited to its own user. */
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

    /** Verifies that requesting a user list sync and a single user sync queues a get job for each. */
    @Test
    fun syncUsersQueuesGetJobs() = runUnitTest {
        val userRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .userRepository

        userRepository.syncUsers()
        userRepository.syncUser(uuid = FakeData.adminUser.uuid)

        val jobs = queuedJobs().filter { it.entityType == EntityType.USER && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.adminUser.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that a user without read permission syncs under its own watermark, observes only itself, and can neither sync nor observe another user. */
    @Test
    fun withoutReadPermission() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = unauthorizedAccount)
        val userUseCases = userDependency.useCases.userUseCases
        val userRepository = userDependency.repositories.userRepository

        assertTrue(actual = userRepository.executeSyncUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.GET)) is JobResult.Success)
        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.OWN_USERS_LAST_SYNC_UTC, userUuid = FakeData.user.uuid))
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.USERS_LAST_SYNC_UTC))

        assertEquals(expected = listOf(element = FakeData.user.uuid), actual = userUseCases.observeUsers().firstOrNull().orEmpty().map { it.uuid })
        assertEquals(expected = FakeData.user.uuid, actual = userUseCases.observeUser(uuid = FakeData.user.uuid).firstOrNull()?.uuid)
        assertNull(actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())

        userRepository.syncUser(uuid = FakeData.adminUser.uuid)
        assertTrue(actual = queuedJobs().none { it.entityUuid == FakeData.adminUser.uuid })

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.adminUser.uuid, entityType = EntityType.USER, type = Job.Type.GET)
        assertTrue(actual = userRepository.executeSyncUser(job = job) is JobResult.Error)
    }

    /** Verifies that a user granted to edit its own user can upsert itself, but not another user. */
    @Test
    fun upsertOwnUser() = runUnitTest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.USER to mapOf(PermissionAction.EDIT to PermissionScope.MINE)))
        val userDependency = dependency.get().getUserDependency(account = account)
        val userUseCases = userDependency.useCases.userUseCases
        val userRepository = userDependency.repositories.userRepository

        userUseCases.upsertUser(user = FakeData.adminUser)
        assertTrue(actual = queuedJobs().isEmpty())

        userUseCases.upsertUser(user = FakeData.user)
        assertEquals(expected = listOf(FakeData.user.uuid), actual = queuedJobs().filter { it.entityType == EntityType.USER && it.type == Job.Type.POST }.map { it.entityUuid })

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.POST)
        assertTrue(actual = userRepository.executeUpsertUser(job = job.copy(payload = encode(value = FakeData.adminUser))) is JobResult.Error)
        assertTrue(actual = userRepository.executeUpsertUser(job = job.copy(payload = encode(value = FakeData.user))) is JobResult.Success)
        assertTrue(actual = userRepository.executeUpsertUser(job = job.copy(payload = encode(value = FakeData.user.copy(deletedAt = now())))) is JobResult.Error)
    }

    /** Verifies that a user without any permission can upsert neither itself nor another user. */
    @Test
    fun upsertUserWithoutPermission() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = unauthorizedAccount)
        val userUseCases = userDependency.useCases.userUseCases
        val userRepository = userDependency.repositories.userRepository

        userUseCases.upsertUser(user = FakeData.adminUser)
        userUseCases.upsertUser(user = FakeData.user)
        assertTrue(actual = queuedJobs().isEmpty())

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.POST)
        assertTrue(actual = userRepository.executeUpsertUser(job = job.copy(payload = encode(value = FakeData.adminUser))) is JobResult.Error)
        assertTrue(actual = userRepository.executeUpsertUser(job = job.copy(payload = encode(value = FakeData.user))) is JobResult.Error)
    }

    /** Verifies that creating another user needs the create action, changing one the edit action on every row, and deleting one the delete action. */
    @Test
    fun upsertOtherUserNeedsItsAction() = runUnitTest {
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.POST)
        val other = encode(value = FakeData.adminUser)
        val deleted = encode(value = FakeData.adminUser.copy(deletedAt = now()))
        suspend fun repository(action: PermissionAction) = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.USER to mapOf(action to PermissionScope.ALL))))
            .repositories
            .userRepository

        assertTrue(actual = repository(action = PermissionAction.CREATE).executeUpsertUser(job = job.copy(payload = other)) is JobResult.Success)
        assertTrue(actual = repository(action = PermissionAction.CREATE).executeUpsertUser(job = job.copy(payload = deleted)) is JobResult.Error)
        assertTrue(actual = repository(action = PermissionAction.EDIT).executeUpsertUser(job = job.copy(payload = other)) is JobResult.Success)
        assertTrue(actual = repository(action = PermissionAction.READ).executeUpsertUser(job = job.copy(payload = other)) is JobResult.Error)
        assertTrue(actual = repository(action = PermissionAction.DELETE).executeUpsertUser(job = job.copy(payload = deleted)) is JobResult.Success)
        assertTrue(actual = repository(action = PermissionAction.DELETE).executeUpsertUser(job = job.copy(payload = other)) is JobResult.Error)
    }

    /** Verifies that a users sync keeps a local user that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncUsersResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val userUseCases = userDependency.useCases.userUseCases
        val userRepository = userDependency.repositories.userRepository
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.GET)

        val newer = FakeData.adminUser.copy(modifiedAt = FakeData.adminUser.modifiedAt + 1.hours, name = "Local")
        userUseCases.upsertUser(user = newer)
        assertTrue(actual = userRepository.executeSyncUsers(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())

        val older = FakeData.adminUser.copy(modifiedAt = FakeData.adminUser.modifiedAt - 1.hours, name = "Local")
        userUseCases.upsertUser(user = older)
        assertTrue(actual = userRepository.executeSyncUsers(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.adminUser, actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())
    }

    /** Verifies that a single user sync keeps a local user that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncUserResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val userUseCases = userDependency.useCases.userUseCases
        val userRepository = userDependency.repositories.userRepository
        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.adminUser.uuid, entityType = EntityType.USER, type = Job.Type.GET)

        val newer = FakeData.adminUser.copy(modifiedAt = FakeData.adminUser.modifiedAt + 1.hours, name = "Local")
        userUseCases.upsertUser(user = newer)
        assertTrue(actual = userRepository.executeSyncUser(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())

        val older = FakeData.adminUser.copy(modifiedAt = FakeData.adminUser.modifiedAt - 1.hours, name = "Local")
        userUseCases.upsertUser(user = older)
        assertTrue(actual = userRepository.executeSyncUser(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.adminUser, actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())
    }

    /** Verifies that a single user sync job without an entity UUID fails. */
    @Test
    fun executeSyncUserWithoutEntityUuid() = runUnitTest {
        val userRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .userRepository

        val jobResult = userRepository.executeSyncUser(job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that a users sync whose watermark is older than the tombstone retention runs a full sync, keeping the received user and deleting the local users it didn't receive, deleted ones included. */
    @Test
    fun executeSyncUsersWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val userRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .userRepository
        val userDao = dependency.get().database.userQueries
        val removed = FakeData.user.copy(uuid = uuid())
        val purged = FakeData.user.copy(uuid = uuid(), deletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days)
        listOf(FakeData.user, removed, purged).forEach { userDao.upsertUser(User = it.toUserSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.USERS_LAST_SYNC_UTC) to expired) }

        val jobResult = userRepository.executeSyncUsers(job = Job(userUuid = Uuid.NIL, entityType = EntityType.USER, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = mockServer.users.map { it.uuid }.toSet(), actual = userDao.getUserUuids().awaitAsList().toSet())
    }
}
