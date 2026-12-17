package com.app.builder.domain.usecase.devicelocation

import kotlin.time.Instant
import kotlin.uuid.Uuid
import com.app.builder.core.config.ServerConfigs
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.usecase.Outcome

/** Defines the business workflows for device location. */
interface DeviceLocationUseCases {

    /**
     * Gets a page of device locations stored after the given timestamp, newest first.
     *
     * @param userUuid The user whose device locations are returned, or `null` to return the device locations of every user.
     * @param lastSyncUtc The fixed lower bound below which results are already synced.
     * @param cursorUtc The `receivedAt` of the last location consumed in the previous page, for descending cursor continuation.
     * @param cursorUuid The UUID of the last location consumed in the previous page, tie-breaking [cursorUtc].
     * @param pageSize The maximum number of entries to return, clamped to [ServerConfigs.maxPageSize].
     * @return [Outcome.Success] with the [DeviceLocation] objects, or [Outcome.Error] when the operation failed.
     */
    suspend fun getDeviceLocations(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<DeviceLocation>>

    /**
     * Gets a single device location by UUID.
     *
     * @param uuid The device location's unique identifier.
     * @return [Outcome.Success] with the [DeviceLocation], [Outcome.NotFound] when it does not exist, or [Outcome.Error] when the operation failed.
     */
    suspend fun getDeviceLocation(uuid: Uuid): Outcome<DeviceLocation>

    /**
     * Inserts a new device location or updates an existing one.
     *
     * @param deviceLocation The [DeviceLocation] to be inserted or updated.
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the operation failed.
     */
    suspend fun upsertDeviceLocation(deviceLocation: DeviceLocation): Outcome<Unit>
}
