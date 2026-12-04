package com.app.builder.domain.gateway.task

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.TaskSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.post
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.Account
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.Task
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.deleteStaleRows
import com.app.builder.domain.scheduler.mergePage
import com.app.builder.domain.scheduler.syncCollection
import com.app.builder.domain.scheduler.toHeaderMap
import database.AppDatabase

/**
 * Gateway implementation for Task Use Cases and Repository.
 *
 * @property account The account of the current user.
 * @property database The SQLite database instance for task data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class TaskGateway(
    private val account: Account,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): TaskUseCases, TaskRepository {

    /** Query interface for the tasks table. */
    private val taskDao = database.taskQueries

    override fun observeTasks(): Flow<List<Task>> {
        account.validatePermission(tag = TAG, entityType = EntityType.TASK, permission = Permission.READ)?.let { return emptyFlow() }

        return taskDao.getTasks(mapper = ::TaskSchema)
            .asFlow { it.toTask() }
            .onStart {
                val job = Job(
                    userUuid = account.userUuid,
                    entityType = EntityType.TASK,
                    type = Job.Type.GET,
                )
                scheduler.queue(job = job)
            }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe tasks", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeTask(uuid: Uuid): Flow<Task?> {
        account.validatePermission(tag = TAG, entityType = EntityType.TASK, permission = Permission.READ)?.let { return emptyFlow() }

        return taskDao.getTask(taskUuid = uuid)
            .asFlow { it.toTask() }
            .map { it.firstOrNull() }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe task", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun upsertTask(task: Task) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.TASK, permission = Permission.WRITE)?.let { return@withContext }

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
        account.validatePermission(tag = TAG, entityType = EntityType.TASK, permission = Permission.READ)?.let { return@withContext }

        val job = Job(
            userUuid = account.userUuid,
            entityType = EntityType.TASK,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncTask(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.TASK, permission = Permission.READ)?.let { return@withContext }

        val job = Job(
            userUuid = account.userUuid,
            entityUuid = uuid,
            entityType = EntityType.TASK,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun executeSyncTasks(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.TASK, permission = Permission.READ)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<Task>(
            tag = TAG,
            name = "tasks",
            job = job,
            database = database,
            url = URL.Tasks,
            lastSyncKey = AppFile.Sync.Key.TASKS_LAST_SYNC_UTC,
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = { items ->
                mergePage(
                    items = items,
                    uuidOf = { it.uuid },
                    modifiedAtOf = { it.modifiedAt },
                    getLocal = { uuids -> taskDao.getTasksByUuids(taskUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
                    upsert = { upsertTaskInDatabase(task = it) }
                )
            },
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.TASK,
                    receivedUuids = receivedUuids,
                    getDeleted = { taskDao.getDeletedTasks().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { taskDao.getTaskUuids().awaitAsList() },
                    delete = { taskDao.deleteTasksByUuids(taskUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncTask(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.TASK, permission = Permission.READ)?.let { return@withContext it.toJobResult() }

        val entityUuid = job.entityUuid ?: return@withContext Throwable(message = "Missing entity uuid").toJobResult()

        when (val result = httpClient.get<Task>(
            request = HttpRequest(
                url = URL.Tasks,
                headerMap = job.toHeaderMap()
            ),
            uuid = entityUuid
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get remote task $entityUuid", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction {
                    syncTaskInDatabase(task = result.data)
                }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to sync task $entityUuid", throwable = it)
                    return@withContext it.toJobResult()
                }
                Telemetry.info(tag = TAG, message = "Successfully fetched task $entityUuid")
                JobResult.Success
            }
        }
    }

    override suspend fun executeUpsertTask(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.TASK, permission = Permission.WRITE)?.let { return@withContext it.toJobResult() }

        val task = job.payload?.let { decode<Task>(value = it) } ?: run {
            val throwable = Throwable(message = "Unable to decode task")
            Telemetry.error(tag = TAG, message = "Invalid task payload", throwable = throwable)
            return@withContext throwable.toJobResult()
        }

        when (val result = httpClient.post<Task, Task>(
            request = HttpRequest(
                url = URL.Tasks,
                headerMap = job.toHeaderMap(),
            ),
            body = task
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to post task", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction {
                    syncTaskInDatabase(task = result.data)
                }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to sync task", throwable = it)
                    return@withContext it.toJobResult()
                }
                Telemetry.info(tag = TAG, message = "Successfully upserted task")
                JobResult.Success
            }
        }
    }

    /**
     * Synchronizes a single remote task with the local database.
     * This function performs a conflict-aware update by fetching the local equivalent of the task and comparing their `modifiedAt` timestamps.
     * The task is only saved to the database if it does not exist locally, or if the remote version is not older than the local one.
     *
     * @param task The remote [Task] domain model to evaluate and potentially save.
     */
    private suspend fun syncTaskInDatabase(task: Task) {
        val localTask = taskDao.getTask(taskUuid = task.uuid).awaitAsOneOrNull()
        if (localTask == null || task.modifiedAt >= localTask.modifiedAt) upsertTaskInDatabase(task = task)
    }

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
