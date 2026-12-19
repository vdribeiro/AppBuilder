package com.app.builder.domain.gateway.devicelocation

import kotlin.uuid.Uuid
import com.app.builder.core.locale.toInstant
import com.app.builder.data.database.DeviceLocationSchema
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

/**
 * Maps a [DeviceLocationSchema] entity to a [DeviceLocation] domain model.
 *
 * @return The corresponding [DeviceLocation] instance.
 */
fun DeviceLocationSchema.toDeviceLocation(): DeviceLocation = DeviceLocation(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    userUuid = userUuid,
    provider = provider,
    fixTime = fixTime,
    deviceTime = deviceTime,
    latitude = latitude,
    longitude = longitude,
    altitude = altitude,
    accuracy = accuracy,
    bearing = bearing,
    speed = speed,
)

/**
 * Maps a [DeviceLocation] domain model to a [DeviceLocationSchema] entity.
 *
 * @return The corresponding [DeviceLocationSchema] instance.
 */
fun DeviceLocation.toDeviceLocationSchema(): DeviceLocationSchema = DeviceLocationSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    userUuid = userUuid,
    provider = provider,
    fixTime = fixTime,
    deviceTime = deviceTime,
    latitude = latitude,
    longitude = longitude,
    altitude = altitude,
    accuracy = accuracy,
    bearing = bearing,
    speed = speed,
)

/**
 * Maps a [DeviceLocationFix] captured on this device to a [DeviceLocation] domain model of the given user.
 *
 * @param userUuid The unique identifier of the user the fix belongs to.
 * @return The corresponding [DeviceLocation] instance.
 */
fun DeviceLocationFix.toDeviceLocation(userUuid: Uuid): DeviceLocation = DeviceLocation(
    uuid = uuid,
    userUuid = userUuid,
    provider = provider,
    fixTime = fixTime.toInstant(),
    deviceTime = deviceTime.toInstant(),
    latitude = latitude,
    longitude = longitude,
    altitude = altitude,
    accuracy = accuracy,
    bearing = bearing,
    speed = speed,
)
