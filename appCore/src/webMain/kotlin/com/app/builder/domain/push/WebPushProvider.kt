package com.app.builder.domain.push

import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.app.builder.WebPushConfig
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.serializer.decode
import com.app.builder.test.ExcludeFromTesting

/** Provider to manage push payloads. */
@ExcludeFromTesting
object WebPushProvider {

    private const val TAG = "WebPushProvider"

    /**
     * Registers the app instance with FCM and sets [PushProvider] token to each Firebase installation ID it reports.
     *
     * @param scope to set the installation IDs in.
     */
    suspend fun observeToken(scope: CoroutineScope) = withContext(context = Dispatcher.Default) {
        runSuspendCatching {
            ensureFirebaseInitialized().await()
            registerFcmWeb(vapidKey = WebPushConfig.VAPID_KEY) { installationId ->
                scope.launch(context = Dispatcher.Default) {
                    PushProvider.setToken(token = installationId)
                }
            }.await()
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to register with FCM web", throwable = it)
        }
        Unit
    }

    /**
     * Observe FCM messages.
     *
     * @param scope to handle payloads.
     */
    suspend fun observeMessages(scope: CoroutineScope) = withContext(context = Dispatcher.Default) {
        runSuspendCatching {
            ensureFirebaseInitialized().await()
            onFcmWebMessage { json ->
                scope.launch(context = Dispatcher.Default) {
                    val payload = decode<PushPayload>(value = json) ?: run {
                        Telemetry.error(tag = TAG, message = "Unable to decode message payload")
                        return@launch
                    }
                    PushProvider.handlePushPayload(pushPayload = payload)
                }
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to observe FCM web messages", throwable = it)
        }
        Unit
    }
}

/**
 * Lazily initializes the Firebase app and messaging SDK, caching the instances on `window.__abFirebase`.
 *
 * @return A [Promise] that resolves once Firebase is ready to use.
 */
@JsFun(
    code = """
    async () => {
        if (window.__abFirebase) return;
        const appMod = await import('firebase/app');
        const msgMod = await import('firebase/messaging');
        const app = appMod.initializeApp(""" + WebPushConfig.FIREBASE_CONFIG_JSON + """);
        window.__abFirebase = { app: app, messaging: msgMod.getMessaging(app), msgMod: msgMod };
    }
"""
)
private external fun ensureFirebaseInitialized(): Promise<JsAny?>

/**
 * Requests notification permission, registers the Firebase messaging service worker, and registers the app instance with FCM.
 * Does nothing when permission is denied or the browser lacks support.
 *
 * @param vapidKey The VAPID public key used to authorize the registration.
 * @param onRegistered Invoked with the Firebase installation ID each time FCM reports one.
 * @return A [Promise] that resolves once the registration has started.
 */
@JsFun(
    code = """
    async (vapidKey, onRegistered) => {
        if (!('serviceWorker' in navigator) || !('Notification' in window)) return;
        const permission = await Notification.requestPermission();
        if (permission !== 'granted') return;
        const registration = await navigator.serviceWorker.register('/firebase-messaging-sw.js');
        const firebase = window.__abFirebase;
        firebase.msgMod.onRegistered(firebase.messaging, (installationId) => { if (installationId) onRegistered(installationId); });
        await firebase.msgMod.register(firebase.messaging, { vapidKey: vapidKey, serviceWorkerRegistration: registration });
    }
"""
)
private external fun registerFcmWeb(vapidKey: String, onRegistered: (String) -> Unit): Promise<JsAny?>

/**
 * Registers [callback] to be invoked with the raw JSON payload string of each foreground FCM message.
 *
 * @param callback Invoked with the message's `data.payload` JSON string.
 */
@JsFun(
    code = """
    (callback) => {
        const firebase = window.__abFirebase;
        firebase.msgMod.onMessage(firebase.messaging, (payload) => {
            const data = payload && payload.data && payload.data.payload ? payload.data.payload : null;
            if (data) callback(data);
        });
    }
"""
)
private external fun onFcmWebMessage(callback: (String) -> Unit)
