package com.app.builder.ui.uri

import androidx.compose.ui.platform.UriHandler
import com.app.builder.core.devicelocation.mapUri
import com.app.builder.core.devicelocation.webMapUri
import com.app.builder.core.telemetry.Telemetry

/**
 * Safely attempts to open a [uri] using the provided [UriHandler].
 * This extension function provides a wrapper around [UriHandler.openUri] to handle common failures gracefully, such as:
 * - Null URI strings.
 * - Malformed or invalid URI formats.
 * - Lack of a corresponding application on the device to handle the URI.
 *
 * If the operation fails, the error is captured and logged instead of crashing the application.
 *
 * @param uri The string representation of the URI to open.
 * @return true if the uri was opened successfully, false otherwise.
 */
fun UriHandler.open(uri: String?): Boolean = runCatching {
    uri ?: throw IllegalArgumentException("Uri is null")
    openUri(uri = uri)
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to open uri: $uri", throwable = it)
}.isSuccess

/**
 * Shows a place in the map app of this platform, or on the Google Maps website when no app opens it: the point at [latitude] and [longitude] when both are given, or else a search for [address].
 * Nothing is opened without both coordinates and with a blank address.
 *
 * @param latitude The latitude in degrees, or `null` when unknown.
 * @param longitude The longitude in degrees, or `null` when unknown.
 * @param address The postal address, or `null` when unknown.
 * @return true if the place was opened, false otherwise.
 */
fun UriHandler.openMap(latitude: Double?, longitude: Double?, address: String?): Boolean {
    val uri = mapUri(latitude = latitude, longitude = longitude, address = address) ?: return false
    val webUri = webMapUri(latitude = latitude, longitude = longitude, address = address)
    return open(uri = uri) || (webUri != uri && open(uri = webUri))
}

private const val TAG = "UriHandler"
