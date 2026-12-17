package com.app.builder.domain.authentication

import kotlinx.serialization.Serializable

/**
 * The replacement of a temporary password, set by a password reset, with a password chosen by the user.
 *
 * @property username The username of the account.
 * @property temporaryPassword The temporary password of the account.
 * @property newPassword The login password to change to.
 */
@Serializable
data class TemporaryPasswordChange(
    val username: String,
    val temporaryPassword: String,
    val newPassword: String
) {
    /**
     * Returns a string representation of the change with the passwords masked.
     *
     * @return A sanitized string excluding the raw password values.
     */
    override fun toString(): String = "TemporaryPasswordChange(username=$username, temporaryPassword=********, newPassword=********)"
}
