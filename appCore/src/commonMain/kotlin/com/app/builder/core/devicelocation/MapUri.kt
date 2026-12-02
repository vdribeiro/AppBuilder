package com.app.builder.core.devicelocation

/**
 * Builds the uri that shows a place in the map app of this platform: the point at [latitude] and [longitude] when both are given, or else a search for [address].
 *
 * @param latitude The latitude in degrees, or `null` when unknown.
 * @param longitude The longitude in degrees, or `null` when unknown.
 * @param address The postal address, or `null` when unknown.
 * @return The uri, or `null` without both coordinates and with a blank address.
 */
fun mapUri(latitude: Double?, longitude: Double?, address: String?): String? =
    mapQuery(latitude = latitude, longitude = longitude, address = address)?.let { platformMapUri(latitude = latitude, longitude = longitude, query = it) }

/**
 * Builds the uri that shows a place on the Google Maps website: the point at [latitude] and [longitude] when both are given, or else a search for [address].
 *
 * @param latitude The latitude in degrees, or `null` when unknown.
 * @param longitude The longitude in degrees, or `null` when unknown.
 * @param address The postal address, or `null` when unknown.
 * @return The uri, or `null` without both coordinates and with a blank address.
 */
fun webMapUri(latitude: Double?, longitude: Double?, address: String?): String? =
    mapQuery(latitude = latitude, longitude = longitude, address = address)?.let { "https://www.google.com/maps/search/?api=1&query=$it" }

/**
 * Builds the text a map searches for: the coordinates when both are given, or else the url-encoded [address].
 *
 * @param latitude The latitude in degrees, or `null` when unknown.
 * @param longitude The longitude in degrees, or `null` when unknown.
 * @param address The postal address, or `null` when unknown.
 * @return The text, or `null` without both coordinates and with a blank address.
 */
private fun mapQuery(latitude: Double?, longitude: Double?, address: String?): String? = when {
    latitude != null && longitude != null -> "$latitude,$longitude"
    else -> address?.trim()?.takeIf { it.isNotEmpty() }?.urlEncoded()
}

/**
 * Percent-encodes this text for a uri: letters, digits and `-._~` are kept, and every other UTF-8 byte is written as `%XX`.
 *
 * @return The encoded text.
 */
private fun String.urlEncoded(): String = buildString {
    this@urlEncoded.encodeToByteArray().forEach { byte ->
        val char = byte.toInt().toChar()
        when {
            byte >= 0 && (char.isLetterOrDigit() || char in "-._~") -> append(char)
            else -> append('%').append((byte.toInt() and 0xFF).toString(radix = 16).uppercase().padStart(length = 2, padChar = '0'))
        }
    }
}

/**
 * Builds the uri that shows a place in the map app of this platform.
 *
 * @param latitude The latitude in degrees, or `null` to search for [query].
 * @param longitude The longitude in degrees, or `null` to search for [query].
 * @param query The text to search for, already url-encoded.
 * @return The uri.
 */
internal expect fun platformMapUri(latitude: Double?, longitude: Double?, query: String): String
