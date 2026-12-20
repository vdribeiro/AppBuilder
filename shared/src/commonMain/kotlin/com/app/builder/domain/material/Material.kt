package com.app.builder.domain.material

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid

/**
 * Material entity.
 *
 * @property uuid The unique, immutable identifier for this material.
 * @property modifiedAt The timestamp indicating when this material was last updated.
 * @property createdAt The timestamp indicating when this material was created, defaulting to [modifiedAt].
 * @property receivedAt The timestamp at which the server last stored this material, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this material was last deleted.
 * @property name The name of the material.
 * @property description The descriptive content detailing the material.
 */
@Serializable
data class Material(
    val uuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val createdAt: Instant = modifiedAt,
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val name: String = "",
    val description: String = ""
) {
    /** Enumerates the [Material] fields that map to a localized display label. */
    @Serializable
    enum class Property {
        UUID,
        CREATED_AT,
        MODIFIED_AT,
        DELETED_AT,
        NAME,
        DESCRIPTION
    }
}
