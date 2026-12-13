package com.app.builder.domain.gateway.push

import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult

/** Defines the repository for push: the notification preferences of the current user. */
interface PushRepository {

    /** Enqueues the synchronization of the notification preferences of the current user. */
    suspend fun syncNotificationPreferences()

    /**
     * Attempts to fetch the notification preferences of the current user from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncNotificationPreferences(job: Job): JobResult

    /**
     * Executes the background job to save a notification preference on the remote server.
     *
     * @param job The persistent background [Job] responsible for the upsert execution.
     * @return The [JobResult].
     */
    suspend fun executeUpsertNotificationPreference(job: Job): JobResult
}
