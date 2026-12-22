package com.app.builder.domain.push

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import android.content.Intent
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.serializer.decode
import com.app.builder.test.ExcludeFromTesting
import com.google.firebase.messaging.FirebaseMessaging

/** Provider to manage push payloads. */
@ExcludeFromTesting
object AndroidPushProvider {
    private const val TAG = "AndroidPushProvider"

    /** A specialized dispatcher limited to a single thread to act as a synchronization lock. */
    private val dispatcher = Dispatchers.Default.limitedParallelism(parallelism = 1)
    /** An isolated scope for the push provider's coroutine operations. */
    private val scope = CoroutineScope(context = dispatcher + SupervisorJob())

    /**
     * Extracts and handles a notification payload from the intent's extras.
     *
     * @param intent The intent that started or was redelivered to the activity.
     */
    fun handleNotificationPayload(intent: Intent) {
        runCatching {
            val payload = intent.getStringExtra(PushPayload.DATA_KEY)?.let { decode<PushPayload>(value = it) } ?: error(message = "Unable to get payload from intent")
            PushProvider.handleNotificationClick(pushPayload = payload)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to handle payload from intent", throwable = it)
        }
    }

    /** Registers the app instance with [FirebaseMessaging]; its installation ID arrives in [setInstallationId]. */
    fun registerFcm() {
        scope.launch {
            runCatching {
                FirebaseMessaging.getInstance().register()
            }.onFailure {
                Telemetry.error(tag = TAG, message = "Unable to register with FCM", throwable = it)
            }
        }
    }

    /**
     * Sets [PushProvider] token to the Firebase installation ID.
     *
     * @param installationId The installation ID FCM registered.
     */
    fun setInstallationId(installationId: String) {
        scope.launch {
            PushProvider.setToken(token = installationId)
        }
    }

    /**
     * Handles a [PushPayload].
     *
     * @param payload to handle.
     * @param init lambda to init the necessary services before processing the [payload].
     */
    fun onPushPayloadReceived(payload: PushPayload, init: suspend () -> Unit) {
        scope.launch {
            init()
            PushProvider.handlePushPayload(pushPayload = payload)
        }
    }
}
