package com.app.builder.core.devicelocation

internal actual fun platformMapUri(latitude: Double?, longitude: Double?, query: String): String = when {
    latitude != null && longitude != null -> "geo:$latitude,$longitude?q=$query"
    else -> "geo:0,0?q=$query"
}
