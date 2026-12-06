@file:ExcludeFromTesting

package com.app.builder

import androidx.compose.ui.window.ComposeViewport
import com.app.builder.domain.push.FcmMessaging
import com.app.builder.test.ExcludeFromTesting
import com.app.builder.ui.App

/**
 * Web application entry point.
 * Starts the application, which runs while this tab owns the database, then mounts the Compose UI into the viewport.
 */
fun main() {
    Application.start()
    ComposeViewport {
        FcmMessaging.start()
        App()
    }
}
