package com.app.builder.ui.navigation.devicelocation

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import com.app.builder.domain.DeviceLocation

/** Actions supported by the Device Location Detail Screen. */
sealed interface DeviceLocationDetailScreenAction {
    /**
     * Updates the time of the fix recorded by the device clock.
     *
     * @param deviceTime The new device time value.
     */
    data class ChangeDeviceTime(val deviceTime: Instant): DeviceLocationDetailScreenAction
    /**
     * Updates the user of the device.
     *
     * @param userUuid The unique identifier of the new user.
     */
    data class ChangeUser(val userUuid: Uuid): DeviceLocationDetailScreenAction
    /**
     * Updates the typed latitude.
     *
     * @param latitude The new latitude text.
     */
    data class ChangeLatitude(val latitude: String): DeviceLocationDetailScreenAction
    /**
     * Updates the typed longitude.
     *
     * @param longitude The new longitude text.
     */
    data class ChangeLongitude(val longitude: String): DeviceLocationDetailScreenAction
    /** Start editing the current device location. */
    data object Edit: DeviceLocationDetailScreenAction
    /** Save the edited device location and stop editing it. */
    data object Save: DeviceLocationDetailScreenAction
    /** Discard the edits, then reload the stored device location and stop editing it. */
    data object Cancel: DeviceLocationDetailScreenAction
    /** Delete the current device location. */
    data object Delete: DeviceLocationDetailScreenAction
    /** Restore the current deleted device location. */
    data object Restore: DeviceLocationDetailScreenAction
}

/**
 * State of the Device Location Detail Screen.
 *
 * @property deviceLocation Device location being viewed or edited, or `null` while it's still loading.
 * @property editing Whether the device location is being edited, which stops it from following the stored device location.
 * @property latitude The latitude as typed.
 * @property longitude The longitude as typed.
 * @property userNames Names of the known users by their unique identifier.
 */
data class DeviceLocationDetailScreenState(
    val deviceLocation: DeviceLocation? = null,
    val editing: Boolean = false,
    val latitude: String = "",
    val longitude: String = "",
    val userNames: ImmutableMap<Uuid, String> = persistentMapOf(),
) {
    /** Whether [latitude] is not a number within ±90. */
    val latitudeError: Boolean
        get() = !latitude.isCoordinate(limit = 90.0)

    /** Whether [longitude] is not a number within ±180. */
    val longitudeError: Boolean
        get() = !longitude.isCoordinate(limit = 180.0)
}

/**
 * Checks whether this text is a number within ±[limit].
 *
 * @param limit The largest absolute value allowed.
 * @return `true` if the text is a valid coordinate.
 */
private fun String.isCoordinate(limit: Double): Boolean = toDoubleOrNull()?.let { it in -limit..limit } == true
