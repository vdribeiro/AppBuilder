package com.app.builder.ui.navigation.registry

import kotlinx.coroutines.Job
import kotlinx.serialization.json.JsonElement
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.data.serializer.prettyJson
import com.app.builder.domain.gateway.registry.RegistryUseCases
import com.app.builder.ui.store.Store

/**
 * Store backing the Registry Detail Screen, observing the registry being viewed.
 *
 * @param state Initial Registry Detail Screen state.
 * @property registryUseCases Use cases used to observe the registry.
 * @property registryUuid Request UUID of the registry being displayed.
 */
class RegistryDetailScreenStore(
    state: RegistryDetailScreenState,
    private val registryUseCases: RegistryUseCases,
    private val registryUuid: String,
): Store<RegistryDetailScreenState, Unit>(initialState = state) {
    init {
        setup()
    }

    /**
     * Observes the registry with [registryUuid].
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = registryUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid registry uuid")
            return@launch
        }

        registryUseCases.observeRegistry(uuid = uuid).observe(id = "registry") { entry ->
            val registry = entry?.registry?.let { it.copy(requestType = it.shownRequestType(), payload = it.payload?.let { payload -> indent(payload = payload) }) }
            updateState { it.copy(registry = registry, userName = entry?.userName, entityName = entry?.registry?.entityName()) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Indents a request body.
     *
     * @param payload The request body.
     * @return The body over several indented lines, or [payload] itself when it is not JSON.
     */
    private fun indent(payload: String): String {
        return decode<JsonElement>(value = payload)?.let { encode(jsonSerializer = prettyJson, value = it) } ?: payload
    }

    companion object {
        private const val TAG = "RegistryDetailScreenStore"
    }
}
