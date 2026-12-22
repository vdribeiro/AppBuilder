package com.app.builder.domain.push

/** Sends push payloads via Firebase Cloud Messaging. */
interface FcmService {

    /**
     * Subscribes a device to the broadcast topic, so it receives broadcast pushes.
     *
     * @param token The Firebase installation ID to subscribe.
     * @return Whether the subscription was successful.
     */
    suspend fun subscribeToBroadcastTopic(token: String): Boolean

    /**
     * Sends a payload to every device subscribed to the broadcast topic.
     *
     * @param pushPayload The payload to send.
     * @return Whether the payload was sent successfully.
     */
    suspend fun sendToBroadcastTopic(pushPayload: PushPayload): Boolean

    /**
     * Sends a payload to a specific set of Firebase installation IDs.
     *
     * @param installationIds The Firebase installation IDs to deliver to.
     * @param pushPayload The payload to send.
     * @return The subset of [installationIds] that FCM reported as no longer registered.
     */
    suspend fun sendToInstallationIds(installationIds: List<String>, pushPayload: PushPayload): List<String>
}
