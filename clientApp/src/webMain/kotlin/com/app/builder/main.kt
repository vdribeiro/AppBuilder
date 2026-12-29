@file:ExcludeFromTesting

package com.app.builder

import kotlinx.browser.window
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeViewport
import com.app.builder.domain.push.FcmMessaging
import com.app.builder.test.ExcludeFromTesting
import com.app.builder.ui.App
import com.app.builder.ui.LocalReloadApp

/**
 * Web application entry point.
 * Starts the application, which runs while this tab owns the database, then mounts the Compose UI into the viewport.
 */
fun main() {
    Application.start()
    ComposeViewport {
        FcmMessaging.start()
        val compositionValues = remember { listOf(element = LocalReloadApp provides { window.location.reload() }) }
        App(compositionValues = compositionValues)
    }
}
