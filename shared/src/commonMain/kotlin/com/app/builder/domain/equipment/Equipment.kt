package com.app.builder.domain.equipment

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid

/**
 * Equipment entity.
 *
 * @property uuid The unique, immutable identifier for this equipment.
 * @property modifiedAt The timestamp indicating when this equipment was last updated.
 * @property createdAt The timestamp indicating when this equipment was created, defaulting to [modifiedAt].
 * @property receivedAt The timestamp at which the server last stored this equipment, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this equipment was last deleted.
 * @property name The name of the equipment.
 * @property description The descriptive content detailing the equipment.
 * @property status The operating status of the equipment.
 */
@Serializable
data class Equipment(
    val uuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val createdAt: Instant = modifiedAt,
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val name: String = "",
    val description: String = "",
    val status: Status = Status.WORKING
) {
    /** Equipment operating status. */
    @Serializable
    enum class Status {
        WORKING,
        MALFUNCTIONING
    }

    /** Enumerates the [Equipment] fields that map to a localized display label. */
    @Serializable
    enum class Property {
        UUID,
        CREATED_AT,
        MODIFIED_AT,
        DELETED_AT,
        NAME,
        DESCRIPTION,
        STATUS
    }
}
