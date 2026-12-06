@file:ExcludeFromTesting

package com.app.builder

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import androidx.compose.ui.window.ComposeViewport
import com.app.builder.core.flow.Dispatcher
import com.app.builder.data.database.DatabaseOwnership
import com.app.builder.domain.push.FcmMessaging
import com.app.builder.test.ExcludeFromTesting
import com.app.builder.ui.App

/** An isolated scope for the entry point's coroutine operations. */
private val scope = CoroutineScope(context = SupervisorJob())

/**
 * Web application entry point.
 * Starts the application while this tab owns the database and releases it while another tab does, then mounts the Compose UI into the viewport.
 */
fun main() {
    scope.launch(context = Dispatcher.Default) {
        DatabaseOwnership.owned.collect { owned ->
            when (owned) {
                true -> Application.start()
                false -> Application.release()
                null -> Unit
            }
        }
    }
    ComposeViewport {
        FcmMessaging.start()
        App()
    }
}
