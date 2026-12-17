package com.app.builder.core.location

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The mean radius of the Earth in meters. */
private const val EARTH_RADIUS = 6_371_000.0

/**
 * Gets the distance between two places over the surface of the Earth.
 *
 * @param latitude The latitude in degrees of the first place.
 * @param longitude The longitude in degrees of the first place.
 * @param otherLatitude The latitude in degrees of the second place.
 * @param otherLongitude The longitude in degrees of the second place.
 * @return The distance in meters.
 */
fun distanceInMeters(latitude: Double, longitude: Double, otherLatitude: Double, otherLongitude: Double): Double {
    val radians = PI / 180.0
    val latitudeDelta = (otherLatitude - latitude) * radians
    val longitudeDelta = (otherLongitude - longitude) * radians
    val haversine = sin(x = latitudeDelta / 2).pow(n = 2) +
            cos(x = latitude * radians) * cos(x = otherLatitude * radians) * sin(x = longitudeDelta / 2).pow(n = 2)
    return 2 * EARTH_RADIUS * asin(x = sqrt(x = haversine).coerceAtMost(maximumValue = 1.0))
}
