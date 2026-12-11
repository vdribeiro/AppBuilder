package com.app.builder.ui.navigation.registry

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import com.app.builder.data.serializer.json
import com.app.builder.domain.EntityType
import com.app.builder.domain.Registry
import com.app.builder.ui.component.list.RegistryItem

/** Actions that can be dispatched to a registry list store. */
sealed interface RegistryListScreenAction {
    /**
     * Selects a registry, navigating to its detail screen.
     *
     * @param registryUuid Request UUID of the registry that was selected.
     */
    data class SelectRegistry(val registryUuid: String): RegistryListScreenAction
}

/**
 * Gets the request type shown for this registry.
 *
 * @return `DELETE` when a `POST` carries a payload with a `deletedAt` value, or [Registry.requestType] otherwise.
 */
internal fun Registry.shownRequestType(): String {
    if (!requestType.equals(other = "POST", ignoreCase = true)) return requestType
    val deletedAt = body()?.get(key = "deletedAt")
    return if (deletedAt == null || deletedAt is JsonNull) requestType else "DELETE"
}

/**
 * Gets the name of the entity targeted by this registry, as written in its payload.
 *
 * @return The title of a task, the username of an account or the name of a user, building, equipment, material or file, or `null` when the payload has none.
 */
internal fun Registry.entityName(): String? {
    val key = when (entityType) {
        EntityType.TASK -> "title"
        EntityType.ACCOUNT -> "username"
        EntityType.USER, EntityType.BUILDING, EntityType.EQUIPMENT, EntityType.MATERIAL, EntityType.FILE -> "name"
        else -> return null
    }
    return (body()?.get(key = key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}

/**
 * Parses the payload of this registry.
 *
 * @return The payload as a JSON object, or `null` when there is none or it is not a JSON object.
 */
private fun Registry.body(): JsonObject? = payload?.let { runCatching { json.parseToJsonElement(string = it) }.getOrNull() } as? JsonObject

/**
 * State of the registry list.
 *
 * @property registries Registries currently displayed.
 * @property selectedRegistryUuid UUID of the registry selected last, kept after its detail screen closes, or `null` when none was selected.
 */
data class RegistryListScreenState(
    val registries: ImmutableList<RegistryItem> = persistentListOf(),
    val selectedRegistryUuid: String? = null,
)
