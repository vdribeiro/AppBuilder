package com.app.builder.domain.gateway.task

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.TaskSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validateAnyPermission
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.gateway.account.validateWrite
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.deleteStaleRows
import com.app.builder.domain.scheduler.mergePage
import com.app.builder.domain.scheduler.postItem
import com.app.builder.domain.scheduler.queueGet
import com.app.builder.domain.scheduler.syncCollection
import com.app.builder.domain.scheduler.syncItem
import com.app.builder.domain.task.Task
import database.AppDatabase

/**
 * Gateway implementation for Task Use Cases and Repository.
 * An account reads every task when [PermissionAction.READ] is granted in [PermissionScope.ALL], only the tasks assigned to its user when it is granted in [PermissionScope.MINE], and none otherwise.
 * Creating, editing and deleting follow the same rule: an action granted in [PermissionScope.ALL] applies to every task, and one granted in [PermissionScope.MINE] only to the tasks assigned to the user of the account.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for task data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class TaskGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): TaskUseCases, TaskRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the tasks table. */
    private val taskDao = database.taskQueries

    /** Whether the account can read every task, rather than only the ones assigned to its user. */
    private val canReadTasks get() = account.hasPermission(permissionType = PermissionType.TASK, action = PermissionAction.READ)

    /** Whether the account can read the tasks assigned to its user. */
    private val canReadOwnTasks get() = account.hasPermission(permissionType = PermissionType.TASK, action = PermissionAction.READ, scope = PermissionScope.MINE)

    override fun observeTasks(): Flow<List<Task>> = currentAccount.flatMapPermissions {
        if (!canReadOwnTasks) return@flatMapPermissions flowOf(value = emptyList())
        val query = when {
            canReadTasks -> taskDao.getTasks(mapper = ::TaskSchema)
            else -> taskDao.getTasksOfUser(userUuid = account.userUuid, mapper = ::TaskSchema)
        }

        return@flatMapPermissions query
            .asFlow { it.toTask() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.TASK) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe tasks", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeTask(uuid: Uuid): Flow<Task?> = currentAccount.flatMapPermissions {
        if (!canReadOwnTasks) return@flatMapPermissions flowOf(value = null)

        return@flatMapPermissions taskDao.getTask(taskUuid = uuid)
            .asFlow { it.toTask() }
            .map { tasks -> tasks.firstOrNull()?.takeIf { canReadTasks || it.userUuid == account.userUuid } }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe task", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun upsertTask(task: Task) = withContext(context = Dispatcher.IO) {
        val stored = taskDao.getTasksByUuids(taskUuids = listOf(task.uuid)).awaitAsList().firstOrNull()
        val mine = task.userUuid == account.userUuid && (stored == null || stored.userUuid == account.userUuid)
        account.validateWrite(tag = TAG, permissionType = PermissionType.TASK, stored = stored != null, deleted = task.deletedAt != null, storedDeleted = stored?.deletedAt != null, mine = mine)?.let { return@withContext }

        database.safeTransaction {
            upsertTaskInDatabase(task = task)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert task", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = task.uuid,
            entityType = EntityType.TASK,
            type = Job.Type.POST,
            payload = encode(value = task)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncTasks() = withContext(context = Dispatcher.IO) {
        if (!canReadOwnTasks) return@withContext

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.TASK)
    }

    override suspend fun syncTask(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        if (!canReadOwnTasks) return@withContext

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.TASK, entityUuid = uuid)
    }

    override suspend fun executeSyncTasks(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.TASK, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<Task>(
            tag = TAG,
            name = "tasks",
            job = job,
            database = database,
            url = URL.Tasks,
            lastSyncKey = if (canReadTasks) SyncFile.Key.TASKS_LAST_SYNC_UTC else SyncFile.Key.OWN_TASKS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeUnless { canReadTasks },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncTasksInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.TASK,
                    receivedUuids = receivedUuids,
                    getDeleted = { taskDao.getDeletedTasks().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = {
                        when {
                            canReadTasks -> taskDao.getTaskUuids().awaitAsList()
                            else -> taskDao.getTaskUuidsOfUser(userUuid = account.userUuid).awaitAsList()
                        }
                    },
                    delete = { taskDao.deleteTasksByUuids(taskUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncTask(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.TASK, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<Task>(
            tag = TAG,
            name = "task",
            job = job,
            database = database,
            url = URL.Tasks,
            save = { syncTasksInDatabase(tasks = listOf(it)) }
        )
    }

    override suspend fun executeUpsertTask(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validateAnyPermission(tag = TAG, permissionType = PermissionType.TASK)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<Task>(
            tag = TAG,
            name = "task",
            job = job,
            database = database,
            url = URL.Tasks,
            save = { syncTasksInDatabase(tasks = listOf(it)) }
        )
    }

    /**
     * Saves the tasks that have no local row, or that are not older than it.
     *
     * @param tasks The tasks to save.
     */
    private suspend fun syncTasksInDatabase(tasks: List<Task>) = mergePage(
        items = tasks,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> taskDao.getTasksByUuids(taskUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertTaskInDatabase(task = it) }
    )

    /**
     * Inserts or updates a task in the local database.
     *
     * @param task The [Task] domain model containing the details to save.
     * @return `true` if the task was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertTaskInDatabase(task: Task): Boolean =
        taskDao.upsertTask(Task = task.toTaskSchema()) > 0

    companion object {
        private const val TAG = "TaskGateway"
    }
}
