package com.app.builder.domain.file

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid

/**
 * File entity, without its content.
 *
 * @property uuid The unique, immutable identifier for this file.
 * @property modifiedAt The timestamp indicating when this file was last updated.
 * @property createdAt The timestamp indicating when this file was created, defaulting to [modifiedAt].
 * @property receivedAt The timestamp at which the server last stored this file, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this file was last deleted.
 * @property name The name of the file.
 * @property contentType The media type of the content.
 * @property checksum The SHA-256 of the content, as lowercase hex, set by the device before the content is uploaded.
 * @property size The size of the content, in bytes, set by the server and `null` until the content matching [checksum] is uploaded.
 * @property public Whether every user that reads files can read this file, rather than only its owner and the users that read all files.
 * @property userUuid The unique identifier of the user that owns the file.
 */
@Serializable
data class FileMetadata(
    val uuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val createdAt: Instant = modifiedAt,
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val name: String = "",
    val contentType: String = "",
    val checksum: String = "",
    val size: Long? = null,
    val public: Boolean = false,
    val userUuid: Uuid
) {
    /** Enumerates the [FileMetadata] fields that map to a localized display label. */
    @Serializable
    enum class Property {
        UUID,
        CREATED_AT,
        MODIFIED_AT,
        DELETED_AT,
        NAME,
        CONTENT_TYPE,
        SIZE,
        PUBLIC,
        USER_UUID,
        USER_NAME
    }
}
