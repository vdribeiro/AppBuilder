package com.app.builder.domain.scheduler

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.EntityType

/** Persistence contract for the background job queue. */
interface JobStore {

    /**
     * Observes jobs currently awaiting execution.
     *
     * @return A flow of pending jobs.
     */
    fun observePendingJobs(): Flow<List<Job>>

    /**
     * Observes jobs either awaiting or currently in execution.
     *
     * @return A flow of pending and running jobs.
     */
    fun observeActiveJobs(): Flow<List<Job>>

    /**
     * Observes the jobs of a user in any of the given states, oldest first.
     *
     * @param userUuid The unique identifier of the user that originated the jobs.
     * @param states The states of the jobs.
     * @return A flow of the user's jobs in [states].
     */
    fun observeJobsOfUser(userUuid: Uuid, states: Set<Job.State>): Flow<List<Job>>

    /**
     * Inserts or updates a job in storage.
     *
     * @param job The [Job] to save.
     * @return `true` if the job was successfully upserted; `false` if an error occurred or no rows were affected.
     */
    suspend fun upsertJob(job: Job): Boolean

    /**
     * Cancels pending jobs sharing the same blueprint as [job].
     *
     * @param job The job configuration blueprint.
     * @return `true` if successful; `false` if an error occurred or no rows were affected.
     */
    suspend fun cancelPendingJobs(job: Job): Boolean

    /**
     * Counts pending jobs that duplicate the given [job] blueprint.
     *
     * @param job The job configuration blueprint.
     * @return The count of duplicate jobs.
     */
    suspend fun getDuplicateJobsCount(job: Job): Long

    /**
     * Resets any [Job.State.RUNNING] jobs back to [Job.State.PENDING].
     *
     * @return The number of rows updated.
     */
    suspend fun resetZombieJobs(): Long

    /**
     * Deletes the [Job.State.COMPLETE] and [Job.State.CANCELED] jobs.
     *
     * @return The number of rows deleted.
     */
    suspend fun purgeFinishedJobs(): Long

    /**
     * Updates a job's state and attempt count in storage.
     *
     * @param job The job to update.
     * @return `true` if successfully updated; `false` if an error occurred or no rows were affected.
     */
    suspend fun updateJobStateAndAttempt(job: Job): Boolean

    /**
     * Gets the UUIDs of the entities of [entityType] with a job either awaiting or currently in execution.
     *
     * @param entityType The entity type of the jobs.
     * @return The UUIDs of the entities with a pending or running job.
     */
    suspend fun getActiveEntityUuids(entityType: EntityType): Set<Uuid>
}
