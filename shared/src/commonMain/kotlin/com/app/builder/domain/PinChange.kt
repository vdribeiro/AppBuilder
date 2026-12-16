package com.app.builder.domain

import kotlinx.serialization.Serializable

/**
 * The change of the PIN of the account a session belongs to.
 *
 * @property refreshToken The refresh token of the session.
 * @property password The login password of the account.
 * @property pin The PIN to change to, of [TagLogin.PIN_LENGTH] digits, or `null` to remove it.
 */
@Serializable
data class PinChange(
    val refreshToken: String,
    val password: String,
    val pin: String?
) {
    /**
     * Returns a string representation of the change with the refresh token, the password and the PIN masked.
     *
     * @return A sanitized string excluding the raw values.
     */
    override fun toString(): String =
        "PinChange(refreshToken=********, password=********, pin=${pin?.let { "********" }})"
}
