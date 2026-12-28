package com.app.builder.domain.push

import kotlinx.coroutines.withContext
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.serializer.encode
import com.app.builder.test.ExcludeFromTesting
import com.google.firebase.messaging.ApnsConfig
import com.google.firebase.messaging.Aps
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.Message
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.MulticastMessage
import com.google.firebase.messaging.Notification

/**
 * Sends push payloads via the Firebase Admin SDK.
 *
 * @property firebaseMessaging The Firebase Cloud Messaging client.
 */
@ExcludeFromTesting
class FcmManager(
    private val firebaseMessaging: FirebaseMessaging
): FcmService {

    override suspend fun subscribeToBroadcastTopic(token: String): Boolean = withContext(context = Dispatcher.IO) {
        runCatching {
            val response = firebaseMessaging.subscribeToTopic(listOf(token), BROADCAST_TOPIC)
            if (response.failureCount > 0) {
                Telemetry.error(tag = TAG, message = "Installation ID refused by the broadcast topic: ${response.errors.joinToString { it.reason }}")
            }
            response.failureCount == 0
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to subscribe installation ID to broadcast topic", throwable = it)
        }.getOrDefault(defaultValue = false)
    }

    override suspend fun sendToBroadcastTopic(pushPayload: PushPayload): Boolean = withContext(context = Dispatcher.IO) {
        runCatching {
            val message = pushPayload.toMessageBuilder().setTopic(BROADCAST_TOPIC).build()
            firebaseMessaging.send(message)
            true
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to send FCM broadcast message", throwable = it)
        }.getOrDefault(defaultValue = false)
    }

    override suspend fun sendToInstallationIds(installationIds: List<String>, pushPayload: PushPayload): List<String> = withContext(context = Dispatcher.IO) {
        val responses = runCatching {
            if (installationIds.isEmpty()) return@withContext emptyList()
            val message = pushPayload.toMulticastMessageBuilder().addAllFids(installationIds).build()
            firebaseMessaging.sendEachForMulticast(message)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to send FCM multicast message", throwable = it)
        }.getOrNull()?.responses.orEmpty()

        val refusals = responses
            .filter { !it.isSuccessful && it.exception?.messagingErrorCode != MessagingErrorCode.UNREGISTERED }
            .map { it.exception?.messagingErrorCode ?: it.exception?.errorCode }
        if (refusals.isNotEmpty()) {
            Telemetry.error(tag = TAG, message = "FCM refused ${refusals.size} of ${installationIds.size} installation IDs for push ${pushPayload.uuid}: ${refusals.joinToString()}")
        }

        responses.mapIndexedNotNull { index, response ->
            val errorCode = response.exception?.messagingErrorCode
            if (!response.isSuccessful && errorCode == MessagingErrorCode.UNREGISTERED) installationIds[index] else null
        }
    }

    /**
     * Builds a single-recipient FCM [Message] carrying the encoded payload as data, plus a visible notification block or a silent APNs flag.
     *
     * @receiver The payload to build a message for.
     * @return The configured message builder.
     */
    private fun PushPayload.toMessageBuilder(): Message.Builder {
        val builder = Message.builder().putData(PushPayload.DATA_KEY, encode(value = this).orEmpty())
        applyNotificationAndApns(builder = builder)
        return builder
    }

    /**
     * Builds a multicast FCM [MulticastMessage] carrying the encoded payload as data, plus a visible notification block or a silent APNs flag.
     *
     * @receiver The payload to build a message for.
     * @return The configured message builder.
     */
    private fun PushPayload.toMulticastMessageBuilder(): MulticastMessage.Builder {
        val builder = MulticastMessage.builder().putData(PushPayload.DATA_KEY, encode(value = this).orEmpty())
        applyNotificationAndApns(builder = builder)
        return builder
    }

    /** Adds a visible notification block to [shown] payloads, or marks the others as data-only for background delivery on iOS via APNs' `content-available` flag. */
    private fun PushPayload.applyNotificationAndApns(builder: Any) {
        val notification = if (shown) Notification.builder().apply {
            when (this@applyNotificationAndApns) {
                is PushPayload.Notification -> setTitle(title).setBody(description)
                is PushPayload.EntityNotification -> setTitle(title).setBody(description)
                is PushPayload.Translations,
                is PushPayload.Configs,
                is PushPayload.Sync,
                is PushPayload.Reset -> Unit
            }
        }.build() else null
        val apnsConfig = ApnsConfig.builder()
            .setAps(Aps.builder().setContentAvailable(true).build())
            .build()

        when (builder) {
            is Message.Builder -> {
                if (notification != null) builder.setNotification(notification)
                builder.setApnsConfig(apnsConfig)
            }

            is MulticastMessage.Builder -> {
                if (notification != null) builder.setNotification(notification)
                builder.setApnsConfig(apnsConfig)
            }
        }
    }

    companion object {
        private const val TAG = "FcmManager"

        /** The FCM topic every device subscribes to in order to receive broadcast payloads. */
        private const val BROADCAST_TOPIC = "broadcast"
    }
}
