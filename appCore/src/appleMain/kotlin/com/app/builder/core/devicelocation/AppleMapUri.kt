package com.app.builder.core.devicelocation

internal actual fun platformMapUri(latitude: Double?, longitude: Double?, query: String): String = when {
    latitude != null && longitude != null -> "https://maps.apple.com/?ll=$latitude,$longitude&q=$query"
    else -> "https://maps.apple.com/?q=$query"
}
