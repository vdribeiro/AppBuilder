package com.app.builder.ui.navigation.job

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job as CoroutinesJob
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.serializer.json
import com.app.builder.domain.EntityType
import com.app.builder.domain.gateway.job.JobUseCases
import com.app.builder.domain.scheduler.Job
import com.app.builder.ui.feature.job.JobItem
import com.app.builder.ui.feature.job.JobItemState
import com.app.builder.ui.store.Store

/**
 * Store backing the Jobs Screen, splitting the current user's jobs into the ones waiting or being sent and the ones that failed.
 *
 * @param state The initial [JobsScreenState].
 * @property jobUseCases Use cases used to observe the jobs of the current user and to run again or cancel a failed job.
 */
class JobsScreenStore(
    state: JobsScreenState,
    private val jobUseCases: JobUseCases,
): Store<JobsScreenState, JobsScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: JobsScreenState, action: JobsScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is JobsScreenAction.Retry -> retry(action = action)
            is JobsScreenAction.OpenDiscardDialog -> updateState { it.copy(discardDialogJob = action.uuid) }
            JobsScreenAction.DismissDiscardDialog -> updateState { it.copy(discardDialogJob = null) }
            JobsScreenAction.Discard -> discard(state = state)
        }
    }

    /**
     * Observes the jobs of the current user.
     *
     * @return The [CoroutinesJob] representing this execution.
     */
    private fun setup(): CoroutinesJob = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        jobUseCases.observeJobs().observe(id = "jobs") { jobs ->
            val [failed, waiting] = jobs.map { it.toJobItem() }.partition { it.state == JobItemState.FAILED }
            val waitingItems = waiting.toImmutableList()
            val failedItems = failed.toImmutableList()
            updateState { it.copy(waiting = waitingItems, failed = failedItems) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Runs the failed job again.
     *
     * @param action The [JobsScreenAction.Retry] action.
     * @return The [CoroutinesJob] representing this execution.
     */
    private fun retry(action: JobsScreenAction.Retry): CoroutinesJob = launch(id = "retry-${action.uuid}") {
        jobUseCases.retryJob(uuid = action.uuid)
    }

    /**
     * Closes the discard dialog and cancels the failed job it asked about.
     *
     * @param state The [JobsScreenState] when the action was dispatched.
     * @return The [CoroutinesJob] representing this execution.
     */
    private fun discard(state: JobsScreenState): CoroutinesJob = launch(id = "discard") {
        val uuid = state.discardDialogJob ?: return@launch
        updateState { it.copy(discardDialogJob = null) }
        jobUseCases.discardJob(uuid = uuid)
    }

    /**
     * Converts this job into a [JobItem], reading the shown request type and the entity name from the payload.
     * The shown request type is `DELETE` for a [Job.Type.DELETE] and for a [Job.Type.POST] whose payload has a `deletedAt` value.
     * The entity name is the title of a task, the username of an account or the name of a user, building, equipment, material or file.
     *
     * @return The job item.
     */
    private fun Job.toJobItem(): JobItem {
        val body = payload?.let { runCatching { json.parseToJsonElement(string = it) }.getOrNull() } as? JsonObject
        val deletedAt = body?.get(key = "deletedAt")
        val nameKey = when (entityType) {
            EntityType.TASK -> "title"
            EntityType.ACCOUNT -> "username"
            EntityType.USER, EntityType.BUILDING, EntityType.EQUIPMENT, EntityType.MATERIAL, EntityType.FILE -> "name"
            else -> null
        }
        return JobItem(
            uuid = uuid,
            action = if (type == Job.Type.DELETE || (deletedAt != null && deletedAt !is JsonNull)) Job.Type.DELETE.name else type.name,
            entityType = entityType,
            entityName = nameKey?.let { (body?.get(key = it) as? JsonPrimitive)?.contentOrNull }?.takeIf { it.isNotBlank() },
            utc = utc,
            state = when (state) {
                Job.State.RUNNING -> JobItemState.RUNNING
                Job.State.FAILED -> JobItemState.FAILED
                else -> JobItemState.PENDING
            },
            attempt = attempt,
            nextAttemptAt = nextAttemptAt,
            retriable = retriable,
        )
    }

    companion object {
        private const val TAG = "JobsScreenStore"
    }
}
