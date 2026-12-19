package com.app.builder.domain.timepunch

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.translation.Translation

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
    /**
     * Time punch source.
     *
     * @property translationKey The [Translation.key] used to look up the localized label for this field.
     */
    @Serializable
    enum class Source(val translationKey: String) {
        MANUAL(translationKey = "time_punch_source_manual"),
        NFC(translationKey = "time_punch_source_nfc")
    }

    /**
     * Why the code a user punched the clock with failed the check of the registered codes.
     *
     * @property translationKey The [Translation.key] used to look up the localized label for this field.
     */
    @Serializable
    enum class Warning(val translationKey: String) {
        /** Codes are registered to punch the clock, and the code is none of them. */
        UNREGISTERED(translationKey = "time_punch_warning_unregistered"),
        /** The code was read away from the place it stays in. */
        OUT_OF_PLACE(translationKey = "time_punch_warning_out_of_place"),
        /** The code stays in a place, and the place it was read in is unknown. */
        LOCATION_UNKNOWN(translationKey = "time_punch_warning_location_unknown")
    }

    /**
     * Enumerates the [TimePunch] fields that map to a localized display label.
     *
     * @property translationKey The [Translation.key] used to look up the localized label for this field.
     */
    @Serializable
    enum class Property(val translationKey: String) {
        UUID(translationKey = "time_punch_uuid"),
        CREATED_AT(translationKey = "time_punch_created_at"),
        MODIFIED_AT(translationKey = "time_punch_modified_at"),
        DELETED_AT(translationKey = "time_punch_deleted_at"),
        USER_UUID(translationKey = "time_punch_user_uuid"),
        USER_NAME(translationKey = "time_punch_user_name"),
        TIME(translationKey = "time_punch_time"),
        SOURCE(translationKey = "time_punch_source"),
        DEVICE_LOCATION_UUID(translationKey = "time_punch_device_location_uuid"),
        WARNING(translationKey = "time_punch_warning")
    }
}
