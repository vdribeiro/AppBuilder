package com.app.builder.domain.gateway.task

import com.app.builder.data.database.TaskSchema
import com.app.builder.domain.task.Task

/**
 * Maps a [TaskSchema] entity to a [Task] domain model.
 *
 * @return The corresponding [Task] instance.
 */
fun TaskSchema.toTask(): Task = Task(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    title = title,
    description = description,
    state = state,
    userUuid = userUuid
)

/**
 * Maps a [Task] domain model to a [TaskSchema] entity.
 *
 * @return The corresponding [TaskSchema] instance.
 */
fun Task.toTaskSchema(): TaskSchema = TaskSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    title = title,
    description = description,
    state = state,
    userUuid = userUuid
)
