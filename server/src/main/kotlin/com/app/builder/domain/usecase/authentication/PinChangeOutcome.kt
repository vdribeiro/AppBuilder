package com.app.builder.domain.usecase.authentication

import kotlin.uuid.Uuid
import com.app.builder.domain.authentication.PinFailure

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

    /** No session matches, the session is expired or the account is disabled. */
    data object Rejected: PinChangeOutcome

    /**
     * The current PIN is missing or wrong, or the new PIN is refused.
     *
     * @property failure Why it is refused.
     */
    data class InvalidPin(val failure: PinFailure): PinChangeOutcome

    /** It failed on the server's side. */
    data object Error: PinChangeOutcome
}
