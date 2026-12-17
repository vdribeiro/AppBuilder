package com.app.builder.domain

import kotlinx.serialization.Serializable

/**
 * The change of the PIN of the account a session belongs to.
 * An account that can log in with its password proves the change with [password]. Any other account proves it with [currentPin], while it has a PIN.
 *
 * @property refreshToken The refresh token of the session.
 * @property password The login password of the account, or `null` for an account that can't log in with its password.
 * @property currentPin The current PIN of the account, or `null` when [password] is given or the account has no PIN.
 * @property pin The PIN to change to, of [TagLogin.PIN_LENGTH] digits, or `null` to remove it.
 */
@Serializable
data class PinChange(
    val refreshToken: String,
    val password: String? = null,
    val currentPin: String? = null,
    val pin: String?
) {
    /**
     * Returns a string representation of the change with the refresh token, the password and the PINs masked.
     *
     * @return A sanitized string excluding the raw values.
     */
    override fun toString(): String =
        "PinChange(" +
                "refreshToken=********, " +
                "password=${password?.let { "********" }}, " +
                "currentPin=${currentPin?.let { "********" }}, " +
                "pin=${pin?.let { "********" }}" +
                ")"
}
