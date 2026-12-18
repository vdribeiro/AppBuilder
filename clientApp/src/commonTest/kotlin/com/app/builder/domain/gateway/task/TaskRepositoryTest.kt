package com.app.builder.domain.gateway.task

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
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.toJobSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class TaskRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.tasks = listOf(FakeData.task)
    }

    /** Verifies that executing a tasks sync job succeeds, records the last sync timestamp, and populates the task list. */
    @Test
    fun executeSyncTasks() = runUnitTest {
        val taskUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .taskUseCases
        val taskRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .taskRepository
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.TASKS_LAST_SYNC_UTC))
        assertTrue(actual = taskUseCases.observeTasks().firstOrNull().orEmpty().isEmpty())

        val jobResult = taskRepository.executeSyncTasks(job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.TASKS_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = FakeData.task), actual = taskUseCases.observeTasks().firstOrNull().orEmpty())
    }

    /** Verifies that a tasks sync saves the latest server receipt time less the sync overlap as its watermark, and that the next tasks sync sends that watermark. */
    @Test
    fun executeSyncTasksSendsTheSavedWatermark() = runUnitTest {
        val taskRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .taskRepository
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET)
        val receivedAt = now()

        assertTrue(actual = taskRepository.executeSyncTasks(job = job) is JobResult.Success)
        val watermark = (receivedAt - ClientConfigs.value.syncOverlapMillis.milliseconds).toString()
        assertEquals(expected = watermark, actual = AppFile.sync.watermark(key = SyncFile.Key.TASKS_LAST_SYNC_UTC))

        it.scheduler.advanceTimeBy(delayTime = 10.minutes)
        assertTrue(actual = taskRepository.executeSyncTasks(job = job) is JobResult.Success)
        val taskRequests = httpClientEngine.requestHistory.filter { request -> request.url.encodedPath == URL.Tasks.path }
        assertEquals(expected = listOf(null, watermark), actual = taskRequests.map { request -> request.url.parameters[Query.LastSyncUtc.parameter] })
    }

    /** Verifies that a tasks sync whose watermark is older than the tombstone retention runs a full sync, and deletes the local tasks it didn't receive unless they have a pending or running job. */
    @Test
    fun executeSyncTasksWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val taskUseCases = userDependency.useCases.taskUseCases
        val taskRepository = userDependency.repositories.taskRepository
        val database = dependency.get().database
        val removed = FakeData.task.copy(uuid = uuid(), title = "Removed")
        val queued = FakeData.task.copy(uuid = uuid(), title = "Queued")
        database.taskQueries.upsertTask(Task = removed.toTaskSchema())
        database.taskQueries.upsertTask(Task = queued.toTaskSchema())
        database.jobQueries.upsertJob(Job = Job(userUuid = FakeData.adminAccount.userUuid, entityUuid = queued.uuid, entityType = EntityType.TASK, type = Job.Type.POST).toJobSchema())
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.TASKS_LAST_SYNC_UTC) to expired) }

        assertTrue(actual = taskRepository.executeSyncTasks(job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET)) is JobResult.Success)

        val taskRequests = httpClientEngine.requestHistory.filter { request -> request.url.encodedPath == URL.Tasks.path }
        assertEquals(expected = listOf(expired, null), actual = taskRequests.map { request -> request.url.parameters[Query.LastSyncUtc.parameter] })
        assertNull(actual = taskUseCases.observeTask(uuid = removed.uuid).firstOrNull())
        assertEquals(expected = queued, actual = taskUseCases.observeTask(uuid = queued.uuid).firstOrNull())
        assertEquals(expected = FakeData.task, actual = taskUseCases.observeTask(uuid = FakeData.task.uuid).firstOrNull())
        assertTrue(actual = AppFile.sync.watermark(key = SyncFile.Key.TASKS_LAST_SYNC_UTC) != expired)
    }

    /** Verifies that a tasks sync deletes the local tasks deleted longer than the tombstone retention ago, unless they have a pending or running job, and keeps the recently deleted ones. */
    @Test
    fun executeSyncTasksPurgesOldDeletedTasks() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val taskUseCases = userDependency.useCases.taskUseCases
        val taskRepository = userDependency.repositories.taskRepository
        val database = dependency.get().database
        val expiredDeletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days
        val old = FakeData.task.copy(uuid = uuid(), deletedAt = expiredDeletedAt)
        val oldQueued = FakeData.task.copy(uuid = uuid(), deletedAt = expiredDeletedAt)
        val oldCompleted = FakeData.task.copy(uuid = uuid(), deletedAt = expiredDeletedAt)
        val recent = FakeData.task.copy(uuid = uuid(), deletedAt = now() - 1.days)
        listOf(old, oldQueued, oldCompleted, recent).forEach { database.taskQueries.upsertTask(Task = it.toTaskSchema()) }
        database.jobQueries.upsertJob(Job = Job(userUuid = FakeData.adminAccount.userUuid, entityUuid = oldQueued.uuid, entityType = EntityType.TASK, type = Job.Type.POST).toJobSchema())
        database.jobQueries.upsertJob(Job = Job(userUuid = FakeData.adminAccount.userUuid, entityUuid = oldCompleted.uuid, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.COMPLETE).toJobSchema())

        assertTrue(actual = taskRepository.executeSyncTasks(job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET)) is JobResult.Success)

        assertNull(actual = taskUseCases.observeTask(uuid = old.uuid).firstOrNull())
        assertNull(actual = taskUseCases.observeTask(uuid = oldCompleted.uuid).firstOrNull())
        assertEquals(expected = oldQueued, actual = taskUseCases.observeTask(uuid = oldQueued.uuid).firstOrNull())
        assertEquals(expected = recent, actual = taskUseCases.observeTask(uuid = recent.uuid).firstOrNull())
    }

    /** Verifies that executing a tasks sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncTasksOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val taskRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .taskRepository

        val jobResult = taskRepository.executeSyncTasks(job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that executing an upsert task job fails without a payload and succeeds once the task is encoded into it. */
    @Test
    fun executeUpsertTask() = runUnitTest {
        val taskUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .taskUseCases
        val taskRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .taskRepository

        assertNull(actual = taskUseCases.observeTask(uuid = FakeData.task.uuid).firstOrNull())

        val task = FakeData.task.copy(title = "Posted Title")
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.POST)
        assertTrue(actual = taskRepository.executeUpsertTask(job = job) is JobResult.Error)

        val jobResult = taskRepository.executeUpsertTask(job = job.copy(payload = encode(value = task)))
        assertTrue(actual = jobResult is JobResult.Success)

        assertEquals(expected = task, actual = taskUseCases.observeTask(uuid = FakeData.task.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert task job fails when the http client flag is disabled. */
    @Test
    fun executeUpsertTaskOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val taskRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .taskRepository

        val job = Job(
            userUuid = Uuid.NIL,
            entityType = EntityType.TASK,
            type = Job.Type.POST,
            payload = encode(value = FakeData.task)
        )
        val jobResult = taskRepository.executeUpsertTask(job = job)
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** An account without any permission, so every task operation is refused. */
    private val unauthorizedAccount: Account = FakeData.account.copy(permissions = emptyMap())

    /** An account that reads, creates, edits and deletes only the tasks assigned to its user. */
    private val ownAccount: Account = FakeData.account.copy(permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full.mapValues { PermissionScope.MINE }))

    /** A task assigned to the user of [ownAccount]. */
    private val ownTask = FakeData.task.copy(uuid = uuid(), title = "Own", userUuid = ownAccount.userUuid)

    /** A task assigned to a user that is neither the admin nor the user of [ownAccount]. */
    private val strangerTask = FakeData.task.copy(uuid = uuid(), title = "Stranger", userUuid = uuid())

    /** A task assigned to the admin user. */
    private val adminTask = FakeData.task.copy(uuid = uuid(), title = "Admin", userUuid = FakeData.adminUser.uuid)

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

    /** Verifies that requesting a task list sync and a single task sync queues a get job for each. */
    @Test
    fun syncTasksQueuesGetJobs() = runUnitTest {
        val taskRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .taskRepository

        taskRepository.syncTasks()
        taskRepository.syncTask(uuid = FakeData.task.uuid)

        val jobs = queuedJobs().filter { it.entityType == EntityType.TASK && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.task.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that a user without read permission observes no tasks, queues no sync and fails every sync job. */
    @Test
    fun withoutReadPermission() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = unauthorizedAccount)
        val taskUseCases = userDependency.useCases.taskUseCases
        val taskRepository = userDependency.repositories.taskRepository

        assertEquals(expected = emptyList(), actual = taskUseCases.observeTasks().firstOrNull())
        assertNull(actual = taskUseCases.observeTask(uuid = FakeData.task.uuid).firstOrNull())

        taskRepository.syncTasks()
        taskRepository.syncTask(uuid = FakeData.task.uuid)
        assertTrue(actual = queuedJobs().isEmpty())

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.task.uuid, entityType = EntityType.TASK, type = Job.Type.GET)
        assertTrue(actual = taskRepository.executeSyncTasks(job = job) is JobResult.Error)
        assertTrue(actual = taskRepository.executeSyncTask(job = job) is JobResult.Error)
    }

    /** Verifies that a user that reads only its own tasks syncs with its own watermark and observes only the tasks assigned to it. */
    @Test
    fun ownScopeReadsOnlyAssignedTasks() = runUnitTest {
        mockServer.tasks = listOf(strangerTask, ownTask, adminTask)
        val userDependency = dependency.get().getUserDependency(account = ownAccount)
        val taskUseCases = userDependency.useCases.taskUseCases
        val taskRepository = userDependency.repositories.taskRepository

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET)
        assertTrue(actual = taskRepository.executeSyncTasks(job = job) is JobResult.Success)
        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.OWN_TASKS_LAST_SYNC_UTC, userUuid = ownAccount.userUuid))
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.TASKS_LAST_SYNC_UTC))

        assertEquals(expected = listOf(element = ownTask), actual = taskUseCases.observeTasks().firstOrNull().orEmpty())
        assertEquals(expected = ownTask, actual = taskUseCases.observeTask(uuid = ownTask.uuid).firstOrNull())
        assertNull(actual = taskUseCases.observeTask(uuid = adminTask.uuid).firstOrNull())
        assertNull(actual = taskUseCases.observeTask(uuid = strangerTask.uuid).firstOrNull())
    }

    /** Verifies that a user that reads only its own tasks queues a get job for the task list and for a single task. */
    @Test
    fun ownScopeQueuesGetJobs() = runUnitTest {
        val taskRepository = dependency.get()
            .getUserDependency(account = ownAccount)
            .repositories
            .taskRepository

        taskRepository.syncTasks()
        taskRepository.syncTask(uuid = ownTask.uuid)

        val jobs = queuedJobs().filter { it.entityType == EntityType.TASK && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, ownTask.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that a full sync of the own tasks, run after an expired watermark, deletes the own tasks it didn't receive and keeps the tasks of other users. */
    @Test
    fun executeSyncOwnTasksWithExpiredWatermarkKeepsOtherUsers() = runUnitTest {
        mockServer.tasks = listOf(ownTask)
        val taskRepository = dependency.get()
            .getUserDependency(account = ownAccount)
            .repositories
            .taskRepository
        val taskDao = dependency.get().database.taskQueries
        val ownRemoved = ownTask.copy(uuid = uuid())
        listOf(ownRemoved, adminTask, strangerTask).forEach { taskDao.upsertTask(Task = it.toTaskSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.OWN_TASKS_LAST_SYNC_UTC, userUuid = ownAccount.userUuid) to expired) }

        assertTrue(actual = taskRepository.executeSyncTasks(job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET)) is JobResult.Success)

        assertNull(actual = taskDao.getTask(taskUuid = ownRemoved.uuid).awaitAsOneOrNull())
        assertNotNull(actual = taskDao.getTask(taskUuid = ownTask.uuid).awaitAsOneOrNull())
        assertNotNull(actual = taskDao.getTask(taskUuid = adminTask.uuid).awaitAsOneOrNull())
        assertNotNull(actual = taskDao.getTask(taskUuid = strangerTask.uuid).awaitAsOneOrNull())
    }

    /** Verifies that a tasks sync keeps a local task that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncTasksResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val taskUseCases = userDependency.useCases.taskUseCases
        val taskRepository = userDependency.repositories.taskRepository
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET)

        val newer = FakeData.task.copy(modifiedAt = FakeData.task.modifiedAt + 1.hours, title = "Local")
        taskUseCases.upsertTask(task = newer)
        assertTrue(actual = taskRepository.executeSyncTasks(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = taskUseCases.observeTask(uuid = FakeData.task.uuid).firstOrNull())

        val older = FakeData.task.copy(modifiedAt = FakeData.task.modifiedAt - 1.hours, title = "Local")
        taskUseCases.upsertTask(task = older)
        assertTrue(actual = taskRepository.executeSyncTasks(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.task, actual = taskUseCases.observeTask(uuid = FakeData.task.uuid).firstOrNull())
    }

    /** Verifies that a single task sync keeps a local task that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncTaskResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val taskUseCases = userDependency.useCases.taskUseCases
        val taskRepository = userDependency.repositories.taskRepository
        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.task.uuid, entityType = EntityType.TASK, type = Job.Type.GET)

        val newer = FakeData.task.copy(modifiedAt = FakeData.task.modifiedAt + 1.hours, title = "Local")
        taskUseCases.upsertTask(task = newer)
        assertTrue(actual = taskRepository.executeSyncTask(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = taskUseCases.observeTask(uuid = FakeData.task.uuid).firstOrNull())

        val older = FakeData.task.copy(modifiedAt = FakeData.task.modifiedAt - 1.hours, title = "Local")
        taskUseCases.upsertTask(task = older)
        assertTrue(actual = taskRepository.executeSyncTask(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.task, actual = taskUseCases.observeTask(uuid = FakeData.task.uuid).firstOrNull())
    }

    /** Verifies that a single task sync job without an entity UUID fails. */
    @Test
    fun executeSyncTaskWithoutEntityUuid() = runUnitTest {
        val taskRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .taskRepository

        val jobResult = taskRepository.executeSyncTask(job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }
}
