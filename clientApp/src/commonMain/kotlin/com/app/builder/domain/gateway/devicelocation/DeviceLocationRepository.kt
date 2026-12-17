package com.app.builder.domain.gateway.devicelocation

import kotlin.uuid.Uuid
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult

/** Defines the repository for device locations. */
interface DeviceLocationRepository {

    /** Enqueues device locations synchronization. */
    suspend fun syncDeviceLocations()

    /**
     * Enqueues a device location synchronization.
     *
     * @param uuid The unique identifier of the device location to sync.
     */
    suspend fun syncDeviceLocation(uuid: Uuid)

    /**
     * Attempts to fetch the latest device locations from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncDeviceLocations(job: Job): JobResult

    /**
     * Attempts to fetch a device location from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncDeviceLocation(job: Job): JobResult

    /**
     * Inserts a new device location or updates an existing one.
     *
     * @param deviceLocation The [DeviceLocation] to be inserted or updated.
     */
    suspend fun upsertDeviceLocation(deviceLocation: DeviceLocation)

    /**
     * Executes the background job to upsert a device location, handling synchronization with the remote server.
     *
     * @param job The persistent background [Job] responsible for the upsert execution.
     * @return The [JobResult].
     */
    suspend fun executeUpsertDeviceLocation(job: Job): JobResult
}
