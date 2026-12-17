package com.app.builder.domain.gateway.authentication

import com.app.builder.domain.PasswordFailure
import com.app.builder.domain.PinFailure

/** The result of a request that sets or removes the PIN of an account. */
sealed interface PinResult {
    /** The PIN was set or removed. */
    data object Success: PinResult

    /**
     * The server refused the password of the account.
     *
     * @property failure Why it refused it.
     */
    data class PasswordRefused(val failure: PasswordFailure): PinResult

    /**
     * The server refused the current PIN, the new PIN, or its removal.
     *
     * @property failure Why it refused it.
     */
    data class PinRefused(val failure: PinFailure): PinResult

    /** The current PIN of the account is locked after too many wrong PINs. */
    data object Locked: PinResult

    /** The server ended or doesn't know the session the request was sent with. */
    data object SessionEnded: PinResult

    /** The request failed for any other reason, such as no connection or a server error. */
    data object Failed: PinResult
}
