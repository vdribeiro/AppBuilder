package com.app.builder.domain.building

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid

/**
 * Building entity.
 *
 * @property uuid The unique, immutable identifier for this building.
 * @property modifiedAt The timestamp indicating when this building was last updated.
 * @property createdAt The timestamp indicating when this building was created, defaulting to [modifiedAt].
 * @property receivedAt The timestamp at which the server last stored this building, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this building was last deleted.
 * @property name The name of the building.
 * @property description The descriptive content detailing the building.
 * @property address The postal address of the building.
 * @property latitude The latitude of the building in degrees, or `null` when unknown.
 * @property longitude The longitude of the building in degrees, or `null` when unknown.
 */
@Serializable
data class Building(
    val uuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val createdAt: Instant = modifiedAt,
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val name: String = "",
    val description: String = "",
    val address: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null
) {
    /** Enumerates the [Building] fields that map to a localized display label. */
    @Serializable
    enum class Property {
        UUID,
        CREATED_AT,
        MODIFIED_AT,
        DELETED_AT,
        NAME,
        DESCRIPTION,
        ADDRESS,
        COORDINATES
    }
}
