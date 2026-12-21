package com.app.builder.ui.feature.job

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.list.ListItem
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.feature.registry.registryTranslationKey
import com.app.builder.ui.feature.registry.requestTypeTranslationKey
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/** The state shown for a [JobItem]. */
enum class JobItemState {
    /** Waiting to be sent. */
    PENDING,
    /** Being sent. */
    RUNNING,
    /** Never sent: it failed for good. */
    FAILED,
}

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

/**
 * The current user's background jobs on this device: a section with the jobs waiting or being sent, and a section with the jobs that failed.
 * A section is left out when it has no job, and a text says everything is synced when both are empty.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param waiting The jobs waiting or being sent, oldest first.
 * @param failed The jobs that failed, oldest first.
 * @param onRetryClick Called with the UUID of a retriable failed job when its retry button is clicked.
 * @param onDiscardClick Called with the UUID of a failed job when its discard button is clicked.
 */
@Composable
fun JobList(
    modifier: Modifier = Modifier,
    waiting: ImmutableList<JobItem> = persistentListOf(),
    failed: ImmutableList<JobItem> = persistentListOf(),
    onRetryClick: (Uuid) -> Unit = {},
    onDiscardClick: (Uuid) -> Unit = {},
) {
    val typography = LocalTypography.current

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 24.dp),
    ) {
        if (waiting.isEmpty() && failed.isEmpty()) item(key = "empty") {
            Text(
                modifier = Modifier
                    .testTag(tag = "jobs_empty")
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                text = getTranslation(key = "jobs_empty"),
                style = typography.bodyMedium
            )
        }
        if (waiting.isNotEmpty()) item(key = "waiting") {
            JobSection(modifier = Modifier.testTag(tag = "jobs_waiting"), title = "jobs_waiting") {
                waiting.forEachIndexed { index, item ->
                    if (index > 0) Divider()
                    JobRow(item = item)
                }
            }
        }
        if (failed.isNotEmpty()) item(key = "failed") {
            JobSection(modifier = Modifier.testTag(tag = "jobs_failed"), title = "jobs_failed") {
                failed.forEachIndexed { index, item ->
                    if (index > 0) Divider()
                    JobRow(item = item, onRetryClick = onRetryClick, onDiscardClick = onDiscardClick)
                }
            }
        }
    }
}

/**
 * A row of the [JobList], showing the entity, the action, when the job was created and its state, or a discard button when the job failed, beside a retry button when it is retriable.
 *
 * @param item The job to show.
 * @param onRetryClick Called with the UUID of the job when its retry button is clicked.
 * @param onDiscardClick Called with the UUID of the job when its discard button is clicked.
 */
@Composable
private fun JobRow(item: JobItem, onRetryClick: (Uuid) -> Unit = {}, onDiscardClick: (Uuid) -> Unit = {}) {
    val typography = LocalTypography.current
    val entityType = getTranslation(key = item.entityType.registryTranslationKey)
    val action = getTranslation(key = requestTypeTranslationKey(requestType = item.action))
    val created = getDateTime(utc = item.utc.toString())
    val retry = item.nextAttemptAt?.takeIf { item.state == JobItemState.PENDING }?.let { getTranslation(key = "jobs_next_attempt", args = arrayOf(getDateTime(utc = it.toString()))) }
    val attempts = item.attempt.takeIf { it > 0 }?.let { getTranslation(key = "jobs_attempts", args = arrayOf(it.toString())) }

    ListItem(
        modifier = Modifier.testTag(tag = item.uuid.toString()),
        overlineText = entityType,
        headlineText = item.entityName ?: entityType,
        supportingText = listOfNotNull("$action · $created", attempts, retry).joinToString(separator = "\n"),
        trailingContent = {
            if (item.state == JobItemState.FAILED) Row {
                Button(
                    modifier = Modifier.testTag(tag = "${item.uuid}_discard"),
                    style = ButtonStyle.TEXT,
                    text = getTranslation(key = "jobs_discard"),
                    onClick = { onDiscardClick(item.uuid) }
                )
                if (item.retriable) Button(
                    modifier = Modifier.testTag(tag = "${item.uuid}_retry"),
                    style = ButtonStyle.TEXT,
                    text = getTranslation(key = "jobs_retry"),
                    onClick = { onRetryClick(item.uuid) }
                )
            } else Text(text = getTranslation(key = item.state.translationKey), style = typography.bodyMedium)
        },
    )
}

/**
 * A titled group of jobs, rendered as a [Card] of stacked rows.
 *
 * @param modifier The [Modifier] to be applied to the section's layout.
 * @param title The translation key of the section's title, shown above the card.
 * @param content The section's rows, executing inside the card's sequential [ColumnScope].
 */
@Composable
private fun JobSection(
    modifier: Modifier = Modifier,
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val typography = LocalTypography.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(space = 8.dp),
    ) {
        Text(text = getTranslation(key = title), style = typography.titleMedium)
        Card(content = content)
    }
}

/** The translation key of the state's label. */
private val JobItemState.translationKey: String
    get() = when (this) {
        JobItemState.PENDING -> "jobs_state_pending"
        JobItemState.RUNNING -> "jobs_state_running"
        JobItemState.FAILED -> "jobs_state_failed"
    }

/** Translations shown by the [JobList] previews. */
private val previewTranslations = mapOf(
    "jobs_waiting" to "Waiting to sync",
    "jobs_failed" to "Failed",
    "jobs_empty" to "Everything is synced.",
    "jobs_state_pending" to "Waiting",
    "jobs_state_running" to "Sending",
    "jobs_state_failed" to "Failed",
    "jobs_attempts" to "Failed attempts: %1\$s",
    "jobs_next_attempt" to "Next try: %1\$s",
    "jobs_retry" to "Retry",
    "jobs_discard" to "Discard",
    "registry_request_type_post" to "Saved",
    "registry_request_type_delete" to "Deleted",
    "registry_entity_type_task" to "Task",
    "registry_entity_type_time_punch" to "Time Punch",
    "registry_entity_type_building" to "Building",
)

@PreviewLightDark
@Composable
private fun JobListPreview() = Preview {
    InjectTranslations(translations = previewTranslations)
    JobList(
        waiting = persistentListOf(
            JobItem(uuid = uuid(), action = "POST", entityType = EntityType.TASK, entityName = "Replace the lobby lights", utc = Instant.parse(input = "2026-12-19T09:30:00Z"), state = JobItemState.RUNNING),
            JobItem(uuid = uuid(), action = "POST", entityType = EntityType.TIME_PUNCH, utc = Instant.parse(input = "2026-12-19T09:32:00Z"), attempt = 2, nextAttemptAt = Instant.parse(input = "2026-12-19T09:40:00Z")),
        ),
        failed = persistentListOf(
            JobItem(uuid = uuid(), action = "DELETE", entityType = EntityType.BUILDING, entityName = "North Warehouse", utc = Instant.parse(input = "2026-12-18T16:05:00Z"), state = JobItemState.FAILED, attempt = 5, retriable = true),
            JobItem(uuid = uuid(), action = "POST", entityType = EntityType.TASK, entityName = "Check the boiler", utc = Instant.parse(input = "2026-12-18T17:20:00Z"), state = JobItemState.FAILED),
        ),
    )
}

@PreviewLightDark
@Composable
private fun JobListEmptyPreview() = Preview {
    InjectTranslations(translations = previewTranslations)
    JobList()
}
