package com.app.builder.domain.permission

import kotlin.time.Instant
import kotlinx.serialization.Serializable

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
