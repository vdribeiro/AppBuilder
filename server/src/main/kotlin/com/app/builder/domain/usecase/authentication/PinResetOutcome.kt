package com.app.builder.domain.usecase.authentication

import kotlin.uuid.Uuid

/** The outcome of resetting the PIN of an account. */
sealed interface PinResetOutcome {
    /**
     * The PIN was replaced with a temporary one.
     *
     * @property userUuid The UUID of the user the account belongs to.
     * @property temporaryPin The temporary PIN, which is not stored and cannot be read again.
     */
    data class Success(val userUuid: Uuid, val temporaryPin: String): PinResetOutcome {
        /**
         * Returns a string representation of the outcome with the temporary PIN masked.
         *
         * @return A sanitized string excluding the raw PIN value.
         */
        override fun toString(): String = "Success(userUuid=$userUuid, temporaryPin=********)"
    }

    /** The user has no account. */
    data object NotFound: PinResetOutcome

    /** The account has no tag, so it can't have a PIN. */
    data object NoTag: PinResetOutcome

    /** It failed on the server's side. */
    data object Error: PinResetOutcome
}
