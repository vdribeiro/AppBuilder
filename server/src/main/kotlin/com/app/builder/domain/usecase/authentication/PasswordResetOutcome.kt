package com.app.builder.domain.usecase.authentication

import kotlin.uuid.Uuid

/** The outcome of resetting the password of an account. */
sealed interface PasswordResetOutcome {
    /**
     * The password was replaced with a temporary one.
     *
     * @property userUuid The UUID of the user the account belongs to.
     * @property temporaryPassword The temporary password, which is not stored and cannot be read again.
     */
    data class Success(val userUuid: Uuid, val temporaryPassword: String): PasswordResetOutcome {
        /**
         * Returns a string representation of the outcome with the temporary password masked.
         *
         * @return A sanitized string excluding the raw password value.
         */
        override fun toString(): String = "Success(userUuid=$userUuid, temporaryPassword=********)"
    }

    /** The user has no account. */
    data object NotFound: PasswordResetOutcome

    /** The account can't log in with its password, so it isn't reset. */
    data object NotAllowed: PasswordResetOutcome

    /** It failed on the server's side. */
    data object Error: PasswordResetOutcome
}
