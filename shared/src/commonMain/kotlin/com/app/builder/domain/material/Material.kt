package com.app.builder.domain.material

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.translation.Translation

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
    /**
     * Enumerates the [Material] fields that map to a localized display label.
     *
     * @property translationKey The [Translation.key] used to look up the localized label for this field.
     */
    @Serializable
    enum class Property(val translationKey: String) {
        UUID(translationKey = "material_uuid"),
        CREATED_AT(translationKey = "material_created_at"),
        MODIFIED_AT(translationKey = "material_modified_at"),
        DELETED_AT(translationKey = "material_deleted_at"),
        NAME(translationKey = "material_name"),
        DESCRIPTION(translationKey = "material_description")
    }
}
