package com.app.builder.domain.gateway.config

import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult

/** Feature flags and configs repository. */
interface ConfigRepository {

    /** Restores the client feature flags and configs saved on the device. */
    suspend fun load()

    /** Enqueues a feature flags synchronization. */
    suspend fun syncFeatureFlags()

    /** Enqueues a remote configs synchronization. */
    suspend fun syncConfigs()

    /** Enqueues a server feature flags synchronization. */
    suspend fun syncServerFeatureFlags()

    /** Enqueues a server configs synchronization. */
    suspend fun syncServerConfigs()

    /**
     * Synchronizes the feature flags from the remote config server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncFeatureFlags(job: Job): JobResult

    /**
     * Synchronizes the remote configs from the remote config server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncConfigs(job: Job): JobResult

    /**
     * Synchronizes the server feature flags from the remote config server, when the account can read configs.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncServerFeatureFlags(job: Job): JobResult

    /**
     * Synchronizes the server configs from the remote config server, when the account can read configs.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncServerConfigs(job: Job): JobResult
}
