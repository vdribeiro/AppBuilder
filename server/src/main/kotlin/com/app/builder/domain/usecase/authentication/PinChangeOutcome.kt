package com.app.builder.domain.usecase.authentication

import kotlin.uuid.Uuid
import com.app.builder.domain.PasswordFailure
import com.app.builder.domain.PinFailure

/** The outcome of changing a PIN. */
sealed interface PinChangeOutcome {
    /**
     * The PIN was changed.
     *
     * @property userUuid The UUID of the user the account belongs to.
     */
    data class Success(val userUuid: Uuid): PinChangeOutcome

    /** The current PIN of the account is locked after too many wrong PINs. */
    data object Locked: PinChangeOutcome

    /** No session matches, the session is expired, the account is disabled or the session was ended by its last wrong password. */
    data object Rejected: PinChangeOutcome

    /**
     * The password is wrong.
     *
     * @property failure Why it is refused.
     */
    data class InvalidPassword(val failure: PasswordFailure): PinChangeOutcome

    /**
     * The new PIN is refused.
     *
     * @property failure Why it is refused.
     */
    data class InvalidPin(val failure: PinFailure): PinChangeOutcome

    /** It failed on the server's side. */
    data object Error: PinChangeOutcome
}
