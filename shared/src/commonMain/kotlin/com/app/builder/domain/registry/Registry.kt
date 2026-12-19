package com.app.builder.domain.registry

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.platform.OS
import com.app.builder.domain.EntityType
import com.app.builder.domain.translation.Translation

/**
 * A registry entry recorded for an incoming request, capturing client and device metadata sourced from the request interceptor.
 *
 * @property requestUuid The unique identifier of the request.
 * @property requestType The HTTP method used for the request.
 * @property requestUtc The UTC timestamp of when the request was made on the client.
 * @property requestSentUtc The UTC timestamp of when the request was sent by the client.
 * @property receivedAt The timestamp at which the server last stored this registry, set by the server and `null` until then.
 * @property userUuid The unique identifier of the authenticated user.
 * @property appVersion The client application version.
 * @property os The operating system family of the client device.
 * @property osVersion The operating system version of the client device.
 * @property brand The manufacturer or brand of the client device.
 * @property model The hardware model of the client device.
 * @property deviceUuid The client device's installation UUID.
 * @property entityUuid The unique identifier of the entity targeted by the request, if any.
 * @property entityType The type of the entity targeted by the request, if any.
 * @property payload The request body, if captured.
 * @property change What a write did to the entity it targets, or `null` for a request that is not such a write.
 */
@Serializable
data class Registry(
    val requestUuid: Uuid,
    val requestType: String,
    val requestUtc: Instant,
    val requestSentUtc: Instant,
    val receivedAt: Instant? = null,
    val userUuid: Uuid,
    val appVersion: String,
    val os: OS,
    val osVersion: String,
    val brand: String,
    val model: String,
    val deviceUuid: Uuid,
    val entityUuid: Uuid?,
    val entityType: EntityType?,
    val payload: String?,
    val change: Change? = null,
) {
    /** What a write did to the entity it targets. */
    @Serializable
    enum class Change {
        /** The entity was not stored before the write. */
        CREATED,
        /** The entity was stored and stays as deleted or not deleted as it was. */
        UPDATED,
        /** The entity was stored and not deleted, and the write deleted it. */
        DELETED,
        /** The entity was stored as deleted, and the write restored it. */
        RESTORED;

        companion object {
            /**
             * Gets the change a write makes from the entity as stored before it and as written.
             *
             * @param stored Whether the entity was stored before the write.
             * @param storedDeleted Whether the stored entity was deleted.
             * @param deleted Whether the written entity is deleted.
             * @return The change of the write.
             */
            fun of(stored: Boolean, storedDeleted: Boolean, deleted: Boolean): Change = when {
                !stored -> CREATED
                deleted && !storedDeleted -> DELETED
                !deleted && storedDeleted -> RESTORED
                else -> UPDATED
            }
        }
    }


    /**
     * Enumerates the [Registry] fields, the name of its user, its item and its device, that map to a localized display label.
     *
     * @property translationKey The [Translation.key] used to look up the localized label for this field.
     */
    @Serializable
    enum class Property(val translationKey: String) {
        REQUEST_UUID(translationKey = "registry_request_uuid"),
        REQUEST_TYPE(translationKey = "registry_request_type"),
        REQUEST_UTC(translationKey = "registry_request_utc"),
        REQUEST_SENT_UTC(translationKey = "registry_request_sent_utc"),
        USER_UUID(translationKey = "registry_user_uuid"),
        USER_NAME(translationKey = "registry_user_name"),
        APP_VERSION(translationKey = "registry_app_version"),
        DEVICE(translationKey = "registry_device"),
        DEVICE_UUID(translationKey = "registry_device_uuid"),
        ENTITY_UUID(translationKey = "registry_entity_uuid"),
        ENTITY_TYPE(translationKey = "registry_entity_type"),
        ITEM(translationKey = "registry_item"),
        PAYLOAD(translationKey = "registry_payload")
    }
}
