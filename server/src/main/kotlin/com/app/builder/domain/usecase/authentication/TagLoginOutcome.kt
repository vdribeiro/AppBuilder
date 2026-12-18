package com.app.builder.domain.usecase.authentication

import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.authentication.PinFailure
import com.app.builder.domain.registeredcode.RegisteredCodeCheck

/** The outcome of a login with a tag. */
sealed interface TagLoginOutcome {
    /**
     * The user is logged in.
     *
     * @property authentication The user, its account and the tokens of the new session.
     * @property check The result of checking the tag against the registered codes, which is never [RegisteredCodeCheck.UNREGISTERED].
     */
    data class Success(val authentication: Authentication, val check: RegisteredCodeCheck = RegisteredCodeCheck.PASSED): TagLoginOutcome

    /** The account is unknown, has no tag, the secret is wrong or the tag is not one of the registered ones. */
    data object Rejected: TagLoginOutcome

    /** The tag is right, but the account is disabled. */
    data object Disabled: TagLoginOutcome

    /** The tag is right, but the password of the account is a temporary one set by a password reset, which has to be replaced first. No session is opened. */
    data object PasswordChangeRequired: TagLoginOutcome

    /**
     * The tag is right, but the PIN is missing, wrong or not set.
     *
     * @property failure Why the PIN is refused.
     */
    data class InvalidPin(val failure: PinFailure): TagLoginOutcome

    /** The login with the tag of the account is locked after too many wrong PINs. */
    data object Locked: TagLoginOutcome

    /** It failed on the server's side. */
    data object Error: TagLoginOutcome
}
