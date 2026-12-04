package com.app.builder.domain.usecase.task

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.select
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.security.uuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.TaskTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.data.serializer.decode
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.PushPayload
import com.app.builder.domain.Task
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.toOutcome
import com.app.builder.toEnumOrNull

/**
 * Gateway implementation for tasks use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property notificationsUseCases Used to save a notification for the users that can read tasks whenever a task is upserted.
 */
class TaskGateway(
    private val database: R2dbcDatabase,
    private val notificationsUseCases: NotificationsUseCases
): TaskUseCases {

    override suspend fun getTasks(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Task>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            TaskTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize)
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
            TaskTable.upsertStamped(uuid = task.uuid, modifiedAt = task.modifiedAt, deletedAt = task.deletedAt) {
                it[TaskTable.title] = task.title
                it[TaskTable.description] = task.description
                it[TaskTable.state] = task.state.name
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert task ${task.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        saveNotification(task = task)

        return@withContext result
    }

    /**
     * Persists a notification to the users with an active account that can read tasks.
     * If the notification service is active, it will trigger a push notification to the users.
     *
     * @param task The [task] to use for the notification.
     */
    private suspend fun saveNotification(task: Task) {
        val users = database.safeTransaction {
            UserAccountTable
                .select(UserAccountTable.userUuid, UserAccountTable.permissions)
                .where { UserAccountTable.deletedAt.isNull() }
                .toList()
                .filter { decode<Map<EntityType, Permission>>(value = it[UserAccountTable.permissions])?.get(EntityType.TASK) != null }
                .map { it[UserAccountTable.userUuid] }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to get users of this task", throwable = it)
        }.getOrDefault(defaultValue = emptyList())

        users.forEach { userUuid ->
            notificationsUseCases.saveNotification(
                PushPayload.EntityNotification(
                    uuid = uuid(),
                    userUuid = userUuid,
                    title = "task",
                    description = "task_updated",
                    entityType = EntityType.TASK,
                    entityUuid = task.uuid,
                ),
            )
        }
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
        receivedAt = this[TaskTable.receivedAt],
        deletedAt = this[TaskTable.deletedAt],
        title = this[TaskTable.title],
        description = this[TaskTable.description],
        state = this[TaskTable.state].toEnumOrNull() ?: run {
            Telemetry.error(tag = TAG, message = "Invalid task state: ${this[TaskTable.state]}")
            return null
        }
    )

    companion object {
        private const val TAG = "TaskGateway"
    }
}
