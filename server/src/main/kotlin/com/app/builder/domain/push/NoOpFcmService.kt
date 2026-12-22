package com.app.builder.domain.push

/** A no-op [FcmService]. */
object NoOpFcmService: FcmService {
    override suspend fun subscribeToBroadcastTopic(token: String): Boolean = true
    override suspend fun sendToBroadcastTopic(pushPayload: PushPayload): Boolean = true
    override suspend fun sendToInstallationIds(installationIds: List<String>, pushPayload: PushPayload): List<String> = emptyList()
}
