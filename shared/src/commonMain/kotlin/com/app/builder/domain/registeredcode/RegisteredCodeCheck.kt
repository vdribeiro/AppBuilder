package com.app.builder.domain.registeredcode

import com.app.builder.core.location.distanceInMeters

/** The result of checking a physical code against the registered codes of the instruction it carries. */
enum class RegisteredCodeCheck {
    /** No code is registered for the instruction, or the code is one of them and, when it stays in a place, it is there. */
    PASSED,
    /** Codes are registered for the instruction, and the code is none of them. */
    UNREGISTERED,
    /** The code is registered for the instruction, but away from the place it stays in. */
    OUT_OF_PLACE,
    /** The code is registered for the instruction and stays in a place, but the place it is in is unknown. */
    LOCATION_UNKNOWN
}

/**
 * Checks a physical code against the registered codes of the instruction it carries.
 *
 * @receiver The registered codes of the instruction that are not deleted.
 * @param type The kind of the code.
 * @param identifier What tells the code apart from every other code of its [type], or `null` when it is unknown.
 * @param latitude The latitude in degrees of the place the code is in, or `null` when it is unknown.
 * @param longitude The longitude in degrees of the place the code is in, or `null` when it is unknown.
 * @param radius The distance in meters a code may be from the place it stays in.
 * @return The result of the check.
 */
fun List<RegisteredCode>.check(
    type: RegisteredCode.Type,
    identifier: String?,
    latitude: Double?,
    longitude: Double?,
    radius: Int
): RegisteredCodeCheck {
    if (isEmpty()) return RegisteredCodeCheck.PASSED
    val registered = filter { it.type == type && it.identifier == identifier }
    if (registered.isEmpty()) return RegisteredCodeCheck.UNREGISTERED
    val inPlace = registered.any { registeredCode ->
        val placeLatitude = registeredCode.latitude ?: return@any true
        val placeLongitude = registeredCode.longitude ?: return@any true
        latitude != null && longitude != null && distanceInMeters(
            latitude = latitude,
            longitude = longitude,
            otherLatitude = placeLatitude,
            otherLongitude = placeLongitude
        ) <= radius
    }
    return when {
        inPlace -> RegisteredCodeCheck.PASSED
        latitude == null || longitude == null -> RegisteredCodeCheck.LOCATION_UNKNOWN
        else -> RegisteredCodeCheck.OUT_OF_PLACE
    }
}
