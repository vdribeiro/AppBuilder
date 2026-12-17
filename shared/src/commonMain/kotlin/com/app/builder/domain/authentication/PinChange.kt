package com.app.builder.domain.authentication

import kotlinx.serialization.Serializable

/**
 * The change of the PIN of the account a session belongs to, proven with its current PIN while it has one.
 *
 * @property refreshToken The refresh token of the session.
 * @property currentPin The current PIN of the account, or `null` when the account has no PIN.
 * @property pin The PIN to change to, of [TagLogin.PIN_LENGTH] digits, or `null` to remove it.
 */
@Serializable
data class PinChange(
    val refreshToken: String,
    val currentPin: String? = null,
    val pin: String?
) {
    /**
     * Returns a string representation of the change with the refresh token and the PINs masked.
     *
     * @return A sanitized string excluding the raw values.
     */
    override fun toString(): String =
        "PinChange(" +
                "refreshToken=********, " +
                "currentPin=${currentPin?.let { "********" }}, " +
                "pin=${pin?.let { "********" }}" +
                ")"
}
