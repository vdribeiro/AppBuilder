package com.app.builder.domain.gateway.config

import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags

/** Feature flags and configs use cases. */
interface ConfigUseCases {

    /** Enqueues a feature flags synchronization. */
    suspend fun syncFeatureFlags()

    /** Enqueues a remote configs synchronization. */
    suspend fun syncConfigs()

    /** Enqueues a server feature flags synchronization. */
    suspend fun syncServerFeatureFlags()

    /** Enqueues a server configs synchronization. */
    suspend fun syncServerConfigs()

    /**
     * Updates feature flags.
     *
     * @param flags The new feature flags.
     * @return The persisted value, or `null` if the request fails.
     */
    suspend fun updateFeatureFlags(flags: ClientFlags): ClientFlags?

    /**
     * Updates configs.
     *
     * @param configs The new configs.
     * @return The persisted value, or `null` if the request fails.
     */
    suspend fun updateConfigs(configs: ClientConfigs): ClientConfigs?

    /**
     * Updates the server feature flags.
     *
     * @param flags The new server feature flags.
     * @return The persisted value, or `null` if the request fails.
     */
    suspend fun updateServerFeatureFlags(flags: ServerFlags): ServerFlags?

    /**
     * Updates the server configs.
     *
     * @param configs The new server configs.
     * @return The persisted value, or `null` if the request fails.
     */
    suspend fun updateServerConfigs(configs: ServerConfigs): ServerConfigs?
}
