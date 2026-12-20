package com.app.builder.domain.task

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid

/**
 * Task entity.
 *
 * @property uuid The unique, immutable identifier for this task.
 * @property modifiedAt The timestamp indicating when this task was last updated.
 * @property createdAt The timestamp indicating when this task was created, defaulting to [modifiedAt].
 * @property receivedAt The timestamp at which the server last stored this task, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this task was last deleted.
 * @property title The title of the task.
 * @property description The descriptive content detailing the task.
 * @property state The task state.
 * @property userUuid The unique identifier of the user the task is assigned to.
 */
@Serializable
data class Task(
    val uuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val createdAt: Instant = modifiedAt,
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val title: String = "",
    val description: String = "",
    val state: State = State.TODO,
    val userUuid: Uuid
) {
    /** Task state. */
    @Serializable
    enum class State {
        TODO,
        COMPLETE
    }

    /** Enumerates the [Task] fields that map to a localized display label. */
    @Serializable
    enum class Property {
        UUID,
        CREATED_AT,
        MODIFIED_AT,
        DELETED_AT,
        TITLE,
        DESCRIPTION,
        STATE,
        USER_UUID,
        USER_NAME
    }
}