package com.app.builder.domain.scheduler

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.EntityType

/**
 * Defines the core capabilities for staging and tracking asynchronous background work.
 * The [Scheduler] orchestrates dispatch logic by serving as the primary bridge to append, modify, or verify job queues destined for persistent execution.
 */
interface Scheduler {

    /** Stops the scheduler loop, suspending until it has fully canceled. */
    suspend fun stop()

    /**
     * Initiates a reactive, persistent stream to observe pending jobs.
     * Combines the database emission with the internet availability stream.
     * If offline, it maps to an empty list to pause execution.
     * When online, pending jobs are routed to independent chains, respecting the in-memory execution lock to prevent duplicate dispatches.
     * If the service is already running, this is a no-op.
     */
    fun start()

    /**
     * Enqueues a new background execution payload into local storage.
     * Evaluates the declared [Job.ConflictPolicy] before writing to disk.
     *
     * @param job The job configuration blueprint.
     */
    suspend fun queue(job: Job)

    /**
     * Cancels the pending jobs sharing the same blueprint as [job].
     *
     * @param job The job configuration blueprint.
     */
    suspend fun cancel(job: Job)

    /**
     * Puts a [Job.retriable] job back to [Job.State.PENDING], with its attempts and retry deadline cleared.
     *
     * @param job The job to run again.
     * @return `true` if the job was put back, `false` if it is not retriable or the job store failed.
     */
    suspend fun retry(job: Job): Boolean

    /**
     * Puts a [Job.State.FAILED] job to [Job.State.CANCELED].
     *
     * @param job The failed job.
     * @return `true` if the job was canceled, `false` if it is not failed or the job store failed.
     */
    suspend fun discard(job: Job): Boolean

    /**
     * Observes the jobs that are pending or running.
     *
     * @return A flow emitting the pending and running jobs, or an empty list when the job store fails.
     */
    fun observeActiveJobs(): Flow<List<Job>>

    /**
     * Observes the jobs of a user in any of the given states, oldest first.
     *
     * @param userUuid The unique identifier of the user that originated the jobs.
     * @param states The states of the jobs.
     * @return A flow emitting the user's jobs in [states], or an empty list when the job store fails.
     */
    fun observeJobsOfUser(userUuid: Uuid, states: Set<Job.State>): Flow<List<Job>>

    /**
     * Gets the UUIDs of the entities of [entityType] with a pending or running job.
     *
     * @param entityType The entity type of the jobs.
     * @return The UUIDs of the entities with a pending or running job.
     * @throws Throwable If the job store fails.
     */
    suspend fun getActiveEntityUuids(entityType: EntityType): Set<Uuid>
}