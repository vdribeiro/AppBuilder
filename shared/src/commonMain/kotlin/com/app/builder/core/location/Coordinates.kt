package com.app.builder.core.location

import kotlin.math.round

/**
 * Checks whether this number is a latitude in degrees.
 *
 * @return `true` if it is within ±90.
 */
fun Double.isLatitude(): Boolean = this in -90.0..90.0

/**
 * Checks whether this number is a longitude in degrees.
 *
 * @return `true` if it is within ±180.
 */
fun Double.isLongitude(): Boolean = this in -180.0..180.0

/**
 * Rounds this coordinate to six decimal places, about 10 cm.
 *
 * @return The rounded coordinate.
 */
fun Double.roundedCoordinate(): Double = round(x = this * 1_000_000) / 1_000_000
