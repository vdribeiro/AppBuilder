package com.app.builder.domain.usecase.authentication

import kotlin.uuid.Uuid
import com.app.builder.domain.authentication.PasswordFailure

/** The outcome of replacing a temporary password. */
sealed interface TemporaryPasswordChangeOutcome {
    /**
     * The temporary password was replaced.
     *
     * @property userUuid The UUID of the user the account belongs to.
     */
    data class Success(val userUuid: Uuid): TemporaryPasswordChangeOutcome

    /** The user is unknown, the temporary password is wrong or expired, or the account has no temporary password. */
    data object Rejected: TemporaryPasswordChangeOutcome

    /** The temporary password is right, but the account is disabled. */
    data object Disabled: TemporaryPasswordChangeOutcome

    /** The username is locked after too many failed logins. */
    data object Locked: TemporaryPasswordChangeOutcome

    /**
     * The new password is refused.
     *
     * @property failure Why it is refused.
     */
    data class InvalidPassword(val failure: PasswordFailure): TemporaryPasswordChangeOutcome

    /** It failed on the server's side. */
    data object Error: TemporaryPasswordChangeOutcome
}
