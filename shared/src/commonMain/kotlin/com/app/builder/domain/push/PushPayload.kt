package com.app.builder.domain.push

import kotlin.uuid.Uuid
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType

/** A type-safe representation of all types of push data. */
@Serializable
sealed interface PushPayload {

    companion object {
        /** The data key carrying the encoded [PushPayload] JSON. */
        const val DATA_KEY = "payload"
    }

    /** The unique identifier for this notification. */
    val uuid: Uuid
    /** The unique identifier for the user associated with this notification. */
    val userUuid: Uuid?
    /** The title of the notification */
    val title: String
    /** The description of the notification */
    val description: String

    /**
     * Represents a general notification.
     *
     * @property uuid The unique identifier for this notification.
     * @property userUuid The unique identifier for the user associated with this notification.
     * @property title The title of the notification.
     * @property description The description of the notification.
     */
    @Serializable
    @SerialName(value = "notification")
    data class Notification(
        override val uuid: Uuid = uuid(),
        override val userUuid: Uuid? = null,
        override val title: String,
        override val description: String,
    ): PushPayload

    /**
     * Represents an entity notification.
     *
     * @property uuid The unique identifier for this notification.
     * @property userUuid The unique identifier for the user associated with this notification.
     * @property title The title of the notification.
     * @property description The description of the notification.
     * @property entityType The type of the associated entity.
     * @property entityUuid The unique identifier for the associated entity, if any.
     * @property silent Whether the notification only requests a sync of the entity, without being shown.
     * @property authorDeviceUuid The unique identifier of the device that made the change, which ignores the notification, if any.
     */
    @Serializable
    @SerialName(value = "entity_notification")
    data class EntityNotification(
        override val uuid: Uuid = uuid(),
        override val userUuid: Uuid,
        override val title: String,
        override val description: String,
        val entityType: EntityType,
        val entityUuid: Uuid? = null,
        val silent: Boolean = false,
        val authorDeviceUuid: Uuid? = null,
    ): PushPayload

    /**
     * Indicative of a translations update.
     *
     * @property uuid The unique identifier for this notification.
     * @property userUuid The unique identifier for the user associated with this notification.
     * @property title The title of the notification.
     * @property description The description of the notification.
     */
    @Serializable
    @SerialName(value = "translations")
    data class Translations(
        override val uuid: Uuid = uuid(),
        override val userUuid: Uuid? = null,
        override val title: String = "translations",
        override val description: String = "",
    ): PushPayload

    /**
     * Request a sync.
     *
     * @property uuid The unique identifier for this notification.
     * @property userUuid The unique identifier for the user associated with this notification.
     * @property title The title of the notification.
     * @property description The description of the notification.
     */
    @Serializable
    @SerialName(value = "sync")
    data class Sync(
        override val uuid: Uuid = uuid(),
        override val userUuid: Uuid? = null,
        override val title: String = "sync",
        override val description: String = "",
    ): PushPayload

    /**
     * Request a client reset.
     *
     * @property uuid The unique identifier for this notification.
     * @property userUuid The unique identifier for the user associated with this notification.
     * @property title The title of the notification.
     * @property description The description of the notification.
     */
    @Serializable
    @SerialName(value = "reset")
    data class Reset(
        override val uuid: Uuid = uuid(),
        override val userUuid: Uuid? = null,
        override val title: String = "reset",
        override val description: String = "",
    ): PushPayload
}
