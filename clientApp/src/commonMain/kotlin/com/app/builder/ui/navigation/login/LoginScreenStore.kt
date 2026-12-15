package com.app.builder.ui.navigation.login

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.PasswordFailure
import com.app.builder.domain.UserCredentials
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.authentication.LoginResult
import com.app.builder.ui.store.Store

/**
 * Store backing the Login Screen, handling credential updates and login submission.
 * When the server asks for a temporary password to be replaced, the screen asks for a new password, and the next submission replaces it and logs in with it.
 *
 * @param state Initial Login Screen state.
 * @property authenticationUseCases Use cases used to submit the login attempt and to replace a temporary password.
 */
class LoginScreenStore(
    state: LoginScreenState,
    private val authenticationUseCases: AuthenticationUseCases
): Store<LoginScreenState, LoginScreenAction>(initialState = state) {
    override fun reducer(state: LoginScreenState, action: LoginScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is LoginScreenAction.UpdateUsername -> updateState { it.copy(username = action.username, passwordChangeRequired = false, newPassword = "", confirmPassword = "") }
            is LoginScreenAction.UpdatePassword -> updateState { it.copy(password = action.password) }
            is LoginScreenAction.UpdateNewPassword -> updateState { it.copy(newPassword = action.newPassword) }
            is LoginScreenAction.UpdateConfirmPassword -> updateState { it.copy(confirmPassword = action.confirmPassword) }
            LoginScreenAction.Submit -> submitLogin(state = state)
            LoginScreenAction.DismissMessage -> updateState { it.copy(message = null, messageArgs = persistentListOf()) }
        }
    }

    /**
     * Handles the login submission, showing a message telling why when the login fails.
     * While [LoginScreenState.passwordChangeRequired], it replaces the temporary password with the confirmed new one and logs in with it, and does nothing while the confirmation differs.
     * The new password is asked for while the server asks for it or refuses the new one, and kept asked for when the request got no answer or failed.
     *
     * @param state The current screen state, providing the username and passwords to submit.
     * @return The [Job] representing this execution.
     */
    private fun submitLogin(state: LoginScreenState): Job = launch(id = "submitLogin") {
        Telemetry.info(tag = TAG, message = "Attempting login for ${state.username}")
        if (state.passwordChangeRequired && (state.newPassword.isBlank() || state.newPassword != state.confirmPassword)) return@launch

        updateState { it.copy(loading = true, message = null, messageArgs = persistentListOf()) }
        val credentials = UserCredentials(username = state.username, password = state.password)
        val result = when {
            state.passwordChangeRequired -> authenticationUseCases.changeTemporaryPassword(credentials = credentials, newPassword = state.newPassword)
            else -> authenticationUseCases.login(credentials = credentials)
        }
        val [message, args] = result.toMessage()
        updateState {
            it.copy(
                loading = false,
                passwordChangeRequired = when (result) {
                    LoginResult.PasswordChangeRequired, is LoginResult.PasswordRefused -> true
                    LoginResult.NoConnection, LoginResult.Failed -> it.passwordChangeRequired
                    else -> false
                },
                message = message,
                messageArgs = args
            )
        }

        Telemetry.info(tag = TAG, message = "Login finished")
    }

    companion object {
        private const val TAG = "LoginScreenStore"
    }
}

/**
 * Maps a login result to the translation key of the message telling the user why the login failed, and the arguments it is formatted with.
 *
 * @receiver The result of the login.
 * @return The translation key, or `null` for [LoginResult.Success], and its arguments.
 */
private fun LoginResult.toMessage(): Pair<String?, ImmutableList<String>> = when (this) {
    is LoginResult.Success -> null to persistentListOf()
    LoginResult.WrongCredentials -> "login_wrong_credentials" to persistentListOf()
    LoginResult.AccountDisabled -> "login_account_disabled" to persistentListOf()
    LoginResult.PasswordChangeRequired -> "login_password_change_required" to persistentListOf()
    is LoginResult.PasswordRefused -> when (val failure = failure) {
        is PasswordFailure.TooShort -> "password_too_short" to persistentListOf(failure.minLength.toString())
        PasswordFailure.TooLong -> "password_too_long" to persistentListOf()
        is PasswordFailure.WrongPassword -> "login_wrong_credentials" to persistentListOf()
    }

    LoginResult.TooManyAttempts -> "login_too_many_attempts" to persistentListOf()
    LoginResult.NoConnection -> "login_no_connection" to persistentListOf()
    LoginResult.Failed -> "login_failed" to persistentListOf()
}
