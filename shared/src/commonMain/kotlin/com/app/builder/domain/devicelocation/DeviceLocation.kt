package com.app.builder.domain.devicelocation

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.domain.translation.Translation

/**
 * A single device location fix reported by a device.
 *
 * @property uuid The unique, immutable identifier for this fix, generated on-device so retried deliveries stay idempotent.
 * @property modifiedAt The timestamp indicating when this fix was last updated.
 * @property createdAt The timestamp indicating when this fix was created, defaulting to [modifiedAt].
 * @property receivedAt The timestamp at which the server last stored this fix, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this fix was last deleted.
 * @property userUuid The unique identifier of the user.
 * @property provider The source of the fix, e.g. "gps", "network", "fused".
 * @property fixTime The UTC of this location fix recorded by the location provider.
 * @property deviceTime The UTC of this location fix recorded by the device clock.
 * @property latitude The latitude in degrees.
 * @property longitude The longitude in degrees.
 * @property altitude The altitude in meters above the WGS84 reference ellipsoid, if available.
 * @property accuracy The estimated radial accuracy in meters.
 * @property bearing The bearing in degrees measured clockwise from true north, if available.
 * @property speed The speed in meters/second over ground, if available.
 */
@Serializable
data class DeviceLocation(
    val uuid: Uuid,
    val modifiedAt: Instant = now(),
    val createdAt: Instant = modifiedAt,
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val userUuid: Uuid,
    val provider: String,
    val fixTime: Instant,
    val deviceTime: Instant,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double?,
    val accuracy: Double,
    val bearing: Double?,
    val speed: Double?,
) {
    /**
     * Enumerates the [DeviceLocation] fields that map to a localized display label.
     *
     * @property translationKey The [Translation.key] used to look up the localized label for this field.
     */
    @Serializable
    enum class Property(val translationKey: String) {
        UUID(translationKey = "device_location_uuid"),
        CREATED_AT(translationKey = "device_location_created_at"),
        MODIFIED_AT(translationKey = "device_location_modified_at"),
        DELETED_AT(translationKey = "device_location_deleted_at"),
        USER_UUID(translationKey = "device_location_user_uuid"),
        USER_NAME(translationKey = "device_location_user_name"),
        PROVIDER(translationKey = "device_location_provider"),
        FIX_TIME(translationKey = "device_location_fix_time"),
        DEVICE_TIME(translationKey = "device_location_device_time"),
        COORDINATES(translationKey = "device_location_coordinates"),
        ALTITUDE(translationKey = "device_location_altitude"),
        ACCURACY(translationKey = "device_location_accuracy"),
        BEARING(translationKey = "device_location_bearing"),
        SPEED(translationKey = "device_location_speed")
    }
}
