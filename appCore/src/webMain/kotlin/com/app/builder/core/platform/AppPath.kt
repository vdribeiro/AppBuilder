package com.app.builder.core.platform

import com.app.builder.App
import com.app.builder.core.kotlin.removeWhitespaces

/** Lowercased, whitespace-stripped app name used as a prefix for browser storage keys. */
private val appName: String by lazy {
    App.name.lowercase().removeWhitespaces()
}

actual val appDataPath: String by lazy { "${appName}_storage" }

actual val appCachePath: String by lazy { "${appName}_cache" }
