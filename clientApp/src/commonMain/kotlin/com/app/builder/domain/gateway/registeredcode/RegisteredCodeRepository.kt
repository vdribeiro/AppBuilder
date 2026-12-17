package com.app.builder.domain.gateway.registeredcode

import kotlin.uuid.Uuid
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult

/** Defines the repository for registered codes. */
interface RegisteredCodeRepository {

    /** Enqueues registered codes synchronization. */
    suspend fun syncRegisteredCodes()

    /**
     * Enqueues a registered code synchronization.
     *
     * @param uuid The unique identifier of the registered code to sync.
     */
    suspend fun syncRegisteredCode(uuid: Uuid)

    /**
     * Attempts to fetch the latest registered codes from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncRegisteredCodes(job: Job): JobResult

    /**
     * Attempts to fetch a registered code from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncRegisteredCode(job: Job): JobResult

    /**
     * Executes the background job to upsert a registered code, handling synchronization with the remote server.
     *
     * @param job The persistent background [Job] responsible for the upsert execution.
     * @return The [JobResult].
     */
    suspend fun executeUpsertRegisteredCode(job: Job): JobResult
}
