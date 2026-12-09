package com.app.builder.domain

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid

/**
 * The login account of a [User], holding what the user is allowed to do.
 *
 * @property userUuid The unique identifier of the user the account belongs to, which also identifies the account.
 * @property modifiedAt The timestamp indicating when this account was last updated.
 * @property receivedAt The timestamp at which the server last stored this account, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this account was disabled, or null while it is active.
 * @property username The unique login username.
 * @property permissions The permissions granted to this account by permission type. If the permission type is not listed, then the account has no access to it.
 */
@Serializable
data class Account(
    val userUuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val username: String = "",
    val permissions: Map<PermissionType, Permission> = emptyMap(),
) {
    /**
     * Checks if the account has a given [permission] for a given [permissionType], as [grants] decides it.
     *
     * @param permissionType to check.
     * @param permission to check.
     * @return true if the account has permission, false otherwise.
     */
    fun hasPermission(permissionType: PermissionType, permission: Permission): Boolean =
        permissions.grants(permissionType = permissionType, permission = permission)

    /**
     * Enumerates the [Account] fields that map to a localized display label.
     *
     * @property translationKey The [Translation.key] used to look up the localized label for this field.
     */
    @Serializable
    enum class Property(val translationKey: String) {
        USER_UUID(translationKey = "account_user_uuid"),
        MODIFIED_AT(translationKey = "account_modified_at"),
        DELETED_AT(translationKey = "account_deleted_at"),
        USERNAME(translationKey = "account_username")
    }
}
