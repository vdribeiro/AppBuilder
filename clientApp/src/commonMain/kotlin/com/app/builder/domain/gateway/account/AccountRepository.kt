package com.app.builder.domain.gateway.account

import kotlin.uuid.Uuid
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult

/** Defines the repository for accounts. */
interface AccountRepository {

    /** Enqueues accounts synchronization. */
    suspend fun syncAccounts()

    /**
     * Enqueues the synchronization of the account of the user with the given [userUuid].
     *
     * @param userUuid The UUID of the user whose account is synchronized.
     */
    suspend fun syncAccount(userUuid: Uuid)

    /**
     * Attempts to fetch the latest accounts from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncAccounts(job: Job): JobResult

    /**
     * Attempts to fetch the account of the user in the [Job.entityUuid] from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncAccount(job: Job): JobResult
}
