package com.app.builder.domain.gateway.devicelocation

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.devicelocation.DeviceLocation

/** Defines the business workflows for device locations. */
interface DeviceLocationUseCases {

    /** Enqueues device locations synchronization. */
    suspend fun syncDeviceLocations()

    /**
     * Observes the list of device locations.
     *
     * @return [Flow] emitting the current list of [DeviceLocation] objects.
     */
    fun observeDeviceLocations(): Flow<List<DeviceLocation>>

    /**
     * Observes a specific device location by its unique identifier.
     *
     * @param uuid The unique identifier of the device location to observe.
     * @return [Flow] emitting the [DeviceLocation] if found, or null if it does not exist.
     */
    fun observeDeviceLocation(uuid: Uuid): Flow<DeviceLocation?>

    /**
     * Inserts a new device location or updates an existing one.
     *
     * @param deviceLocation The [DeviceLocation] to be inserted or updated.
     */
    suspend fun upsertDeviceLocation(deviceLocation: DeviceLocation)
}
