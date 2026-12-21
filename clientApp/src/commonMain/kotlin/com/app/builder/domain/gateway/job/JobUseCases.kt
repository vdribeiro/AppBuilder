package com.app.builder.domain.gateway.job

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.scheduler.Job

/** Defines the business workflows for following the background jobs of the current user. */
interface JobUseCases {

    /**
     * Observes the current user's jobs on this device that are pending, running or failed, leaving out the [Job.Type.GET] jobs.
     *
     * @return A flow emitting the jobs, oldest first.
     */
    fun observeJobs(): Flow<List<Job>>

    /**
     * Runs again a [Job.retriable] job of the current user.
     *
     * @param uuid The UUID of the job.
     */
    suspend fun retryJob(uuid: Uuid)

    /**
     * Cancels a failed job of the current user, so its change is never sent.
     *
     * @param uuid The UUID of the job.
     */
    suspend fun discardJob(uuid: Uuid)
}
