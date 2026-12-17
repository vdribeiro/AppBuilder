package com.app.builder.domain.account

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.grants
import com.app.builder.domain.user.User

/**
 * The login account of a [User], holding what the user is allowed to do.
 *
 * @property userUuid The unique identifier of the user the account belongs to, which also identifies the account.
 * @property modifiedAt The timestamp indicating when this account was last updated.
 * @property receivedAt The timestamp at which the server last stored this account, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this account was disabled, or null while it is active.
 * @property username The unique login username.
 * @property permissions The permissions granted to this account by permission type. If the permission type is not listed, then the account has no access to it.
 * @property loginMethods The ways this account can log in, set by an administrator and never empty.
 * @property minTagLoginTier Whether this account's tag is enough to log in or also needs its PIN, set by an administrator. A lower tier never weakens an account that has a PIN, whose tag always needs it.
 * @property tagCreatedAt The timestamp at which the tag of this account was created, or `null` while it has none. Set by the server only.
 * @property pinSetAt The timestamp at which the PIN of this account was set, or `null` while it has none, which it always is while it has no tag. Set by the server only.
 */
@Serializable
data class Account(
    val userUuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val username: String = "",
    val permissions: Map<PermissionType, Permission> = emptyMap(),
    val loginMethods: Set<LoginMethod> = setOf(LoginMethod.PASSWORD, LoginMethod.TAG),
    val minTagLoginTier: TagLoginTier = TagLoginTier.TAG,
    val tagCreatedAt: Instant? = null,
    val pinSetAt: Instant? = null,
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
}
