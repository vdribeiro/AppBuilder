package com.app.builder.domain.push

import kotlinx.coroutines.channels.Channel

/**
 * A [FcmService] recording every topic and multicast send, so tests can assert exactly what was delivered and to which tokens.
 *
 * @property unregisteredTokens The installation IDs reported back as no longer registered whenever a multicast targets them.
 */
class FakeFcmService(private val unregisteredTokens: Set<String> = emptySet()): FcmService {

    /** Emits the payload of each [sendToBroadcastTopic] call. */
    val broadcasts = Channel<PushPayload>(capacity = Channel.UNLIMITED)

    /** Emits the installation IDs of each [sendToInstallationIds] call. */
    val multicasts = Channel<List<String>>(capacity = Channel.UNLIMITED)

    override suspend fun subscribeToBroadcastTopic(token: String): Boolean = true

    override suspend fun sendToBroadcastTopic(pushPayload: PushPayload): Boolean {
        broadcasts.trySend(element = pushPayload)
        return true
    }

    override suspend fun sendToInstallationIds(installationIds: List<String>, pushPayload: PushPayload): List<String> {
        multicasts.trySend(element = installationIds)
        return installationIds.filter { it in unregisteredTokens }
    }
}
