package com.app.builder.domain.timepunch

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid

/**
 * Time punch entity, a point in time at which a user punched the clock.
 *
 * @property uuid The unique, immutable identifier for this time punch.
 * @property modifiedAt The timestamp indicating when this time punch was last updated.
 * @property createdAt The timestamp indicating when this time punch was created, defaulting to [modifiedAt].
 * @property receivedAt The timestamp at which the server last stored this time punch, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this time punch was last deleted.
 * @property userUuid The unique identifier of the user that punched the clock.
 * @property time The UTC at which the user punched the clock.
 * @property source The time punch source.
 * @property deviceLocationUuid The unique identifier of the device location recorded with this time punch, or `null` when none was recorded.
 * @property warning Why the code the user punched the clock with failed the check of the registered codes, or `null` when it passed or none was made.
 */
@Serializable
data class TimePunch(
    val uuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val createdAt: Instant = modifiedAt,
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val userUuid: Uuid,
    val time: Instant = now(),
    val source: Source = Source.MANUAL,
    val deviceLocationUuid: Uuid? = null,
    val warning: Warning? = null
) {
    /** Time punch source. */
    @Serializable
    enum class Source {
        MANUAL,
        NFC
    }

    /** Why the code a user punched the clock with failed the check of the registered codes. */
    @Serializable
    enum class Warning {
        /** Codes are registered to punch the clock, and the code is none of them. */
        UNREGISTERED,
        /** The code was read away from the place it stays in. */
        OUT_OF_PLACE,
        /** The code stays in a place, and the place it was read in is unknown. */
        LOCATION_UNKNOWN
    }

    /** Enumerates the [TimePunch] fields that map to a localized display label. */
    @Serializable
    enum class Property {
        UUID,
        CREATED_AT,
        MODIFIED_AT,
        DELETED_AT,
        USER_UUID,
        USER_NAME,
        TIME,
        SOURCE,
        DEVICE_LOCATION_UUID,
        WARNING
    }
}
