package com.app.builder.domain.usecase.task

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.kotlin.toEnumOrNull
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.TaskTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.task.Task
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for tasks use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class TaskGateway(
    private val database: R2dbcDatabase
): TaskUseCases {

    override suspend fun getTasks(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Task>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            TaskTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize, where = userUuid?.let { TaskTable.userUuid eq it })
                .mapNotNull { it.toTask() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get tasks since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getTask(uuid: Uuid): Outcome<Task> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            TaskTable
                .getRow(uuid = uuid)
                ?.toTask()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get task $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertTask(task: Task): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            TaskTable.upsertStamped(uuid = task.uuid, createdAt = task.createdAt, modifiedAt = task.modifiedAt, deletedAt = task.deletedAt) {
                it[TaskTable.title] = task.title
                it[TaskTable.description] = task.description
                it[TaskTable.state] = task.state.name
                it[TaskTable.userUuid] = task.userUuid
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert task ${task.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        return@withContext result
    }

    /**
     * Maps a database row to a [Task] domain model.
     *
     * @receiver A row from the [TaskTable].
     * @return The mapped [Task], or `null` if the stored state is unrecognized.
     */
    private fun ResultRow.toTask(): Task? = Task(
        uuid = this[TaskTable.uuid],
        modifiedAt = this[TaskTable.modifiedAt],
        createdAt = this[TaskTable.createdAt],
        receivedAt = this[TaskTable.receivedAt],
        deletedAt = this[TaskTable.deletedAt],
        title = this[TaskTable.title],
        description = this[TaskTable.description],
        state = this[TaskTable.state].toEnumOrNull() ?: run {
            Telemetry.error(tag = TAG, message = "Invalid task state: ${this[TaskTable.state]}")
            return null
        },
        userUuid = this[TaskTable.userUuid]
    )

    companion object {
        private const val TAG = "TaskGateway"
    }
}
