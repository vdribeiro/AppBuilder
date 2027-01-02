package com.app.builder.domain.permission

import kotlin.time.Instant
import kotlinx.serialization.Serializable
import com.app.builder.domain.account.Account

/**
 * The authorization state of a user.
 *
 * @property permissions The permissions granted to the user by permission type.
 * @property deletedAt When the account was deleted, or null while it is active.
 */
@Serializable
data class UserAccess(
    val permissions: Permissions,
    val deletedAt: Instant?
)

/**
 * Maps an [Account] to the [UserAccess] of its user.
 *
 * @return The corresponding [UserAccess] instance.
 */
fun Account.toUserAccess(): UserAccess = UserAccess(permissions = permissions, deletedAt = deletedAt)
