package com.app.builder.core.devicelocation

internal actual fun platformMapUri(latitude: Double?, longitude: Double?, query: String): String = "https://www.google.com/maps/search/?api=1&query=$query"
