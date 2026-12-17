package com.app.builder.ui.feature.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.gateway.authentication.PasswordResult

/**
 * Maps the result of a request that sets a password to the translation key of the message telling the user why it failed, and the arguments it is formatted with.
 *
 * @receiver The result of the request.
 * @param fallback The translation key of the message shown when the password wasn't the problem.
 * @return The translation key and its arguments.
 */
internal fun PasswordResult<*>.toMessage(fallback: String): Pair<String, ImmutableList<String>> = when (this) {
    is PasswordResult.Success, PasswordResult.Failed -> fallback to persistentListOf()
    PasswordResult.SessionEnded -> "password_session_ended" to persistentListOf()
    is PasswordResult.Refused -> when (val failure = failure) {
        is PasswordFailure.TooShort -> "password_too_short" to persistentListOf(failure.minLength.toString())
        PasswordFailure.TooLong -> "password_too_long" to persistentListOf()
        is PasswordFailure.WrongPassword -> when (failure.remainingAttempts) {
            1 -> "password_wrong_last" to persistentListOf()
            else -> "password_wrong" to persistentListOf(failure.remainingAttempts.toString())
        }
    }
}
