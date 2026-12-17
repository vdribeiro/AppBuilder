package com.app.builder.domain.gateway.authentication

import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.authentication.PinFailure
import com.app.builder.domain.user.User

/** The result of a login. */
sealed interface LoginResult {
    /**
     * The user is logged in.
     *
     * @property user The logged in user.
     */
    data class Success(val user: User): LoginResult

    /** The server refused the username or the password, or the tag. */
    data object WrongCredentials: LoginResult

    /** The credentials are right, but the account is disabled. */
    data object AccountDisabled: LoginResult

    /** The password is a temporary one set by a password reset, which has to be replaced before logging in. */
    data object PasswordChangeRequired: LoginResult

    /**
     * The server refused the new password that was to replace a temporary one.
     *
     * @property failure Why it refused it.
     */
    data class PasswordRefused(val failure: PasswordFailure): LoginResult

    /** The credentials are right, but the account can't log in with a password. */
    data object MethodNotAllowed: LoginResult

    /**
     * The tag is right, but its PIN is missing, wrong or not set.
     *
     * @property failure Why the PIN is refused.
     */
    data class PinRefused(val failure: PinFailure): LoginResult

    /** The login is refused for too many requests or, with a tag, for too many wrong PINs. */
    data object TooManyAttempts: LoginResult

    /** The server gave no answer and the credentials don't match a session stored on the device. */
    data object NoConnection: LoginResult

    /** The login failed for any other reason, such as a server error. */
    data object Failed: LoginResult
}
