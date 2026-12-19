package com.app.builder.domain.user

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.account.Account
import com.app.builder.domain.translation.Translation

/**
 * A person, who may or may not hold an [Account] to log in with.
 *
 * @property uuid The unique identifier for the user.
 * @property modifiedAt The timestamp indicating when this user was last updated.
 * @property createdAt The timestamp indicating when this user was created, defaulting to [modifiedAt].
 * @property receivedAt The timestamp at which the server last stored this user, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this user was last deleted.
 * @property name The display name of the user.
 * @property avatar The URL to the user's profile image, or null if not set.
 */
@Serializable
data class User(
    val uuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val createdAt: Instant = modifiedAt,
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val name: String = "",
    val avatar: String? = null,
) {
    /**
     * Enumerates the [User] fields that map to a localized display label.
     *
     * @property translationKey The [Translation.key] used to look up the localized label for this field.
     */
    @Serializable
    enum class Property(val translationKey: String) {
        UUID(translationKey = "user_uuid"),
        CREATED_AT(translationKey = "user_created_at"),
        MODIFIED_AT(translationKey = "user_modified_at"),
        DELETED_AT(translationKey = "user_deleted_at"),
        NAME(translationKey = "user_name"),
        AVATAR(translationKey = "user_avatar"),
        ACCOUNT(translationKey = "user_account")
    }
}