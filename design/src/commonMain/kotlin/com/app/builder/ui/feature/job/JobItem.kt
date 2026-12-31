package com.app.builder.ui.feature.job

import kotlin.time.Instant
import kotlin.uuid.Uuid
import androidx.compose.runtime.Immutable
import com.app.builder.domain.EntityType

/**
 * A background job row of the [JobList].
 *
 * @property uuid The unique identifier of the job, also the key of its row.
 * @property action The shown request type, such as `POST` or `DELETE`.
 * @property entityType The type of the entity the job changes.
 * @property entityName The name of the entity the job changes, or `null` when it has none.
 * @property utc When the job was created.
 * @property state The state of the job.
 * @property attempt The number of failed attempts.
 * @property nextAttemptAt When the job is tried again, or `null` when it is not waiting for a retry.
 * @property retriable Whether the job failed after its last allowed attempt, so it can be run again.
 */
@Immutable
data class JobItem(
    val uuid: Uuid,
    val action: String,
    val entityType: EntityType,
    val entityName: String? = null,
    val utc: Instant,
    val state: JobItemState = JobItemState.PENDING,
    val attempt: Int = 0,
    val nextAttemptAt: Instant? = null,
    val retriable: Boolean = false,
)
