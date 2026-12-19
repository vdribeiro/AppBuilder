package com.app.builder.ui.navigation.login

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.authentication.PinFailure
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.authentication.LoginResult
import com.app.builder.ui.store.Store

/**
 * Store backing the Login Screen, handling credential updates and login submission.
 * When the server asks for a temporary password to be replaced, the screen asks for a new password, and the next submission replaces it and logs in with it.
 * A tapped tag logs in at once, unless another user is logged in on this device, and the screen asks for its PIN when the login needs one.
 *
 * @param state Initial Login Screen state.
 * @property authenticationUseCases Use cases used to submit the login attempt, with credentials or a tag, and to replace a temporary password.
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
            is LoginScreenAction.LoginWithTag -> loginWithTag(tagLogin = action.tagLogin)
            is LoginScreenAction.UpdatePin -> updatePin(pin = action.pin)
            LoginScreenAction.CancelTagLogin -> updateState { it.copy(tag = null, pinRequired = false, pin = "") }
            LoginScreenAction.Submit -> when {
                state.tag != null && state.pinRequired -> if (state.pin.length == TagLogin.PIN_LENGTH) submitTagLogin(tagLogin = state.tag.copy(pin = state.pin))
                else -> submitLogin(state = state)
            }

            LoginScreenAction.DismissMessage -> updateState { it.copy(message = null, messageArgs = persistentListOf()) }
        }
    }

    /**
     * Logs in with a tag that was tapped, unless another user is logged in on this device, whose session a tag never replaces.
     *
     * @param tagLogin The tag to log in with.
     * @return The [Job] representing this execution.
     */
    private fun loginWithTag(tagLogin: TagLogin): Job = launch(id = "loginWithTag") {
        val currentUser = authenticationUseCases.observeCurrentUser().first()
        if (currentUser != null && currentUser.uuid != tagLogin.userUuid) {
            Telemetry.info(tag = TAG, message = "Ignoring the tag of user ${tagLogin.userUuid} while user ${currentUser.uuid} is logged in")
            return@launch
        }
        updateState { it.copy(tag = tagLogin, pinRequired = false, pin = "") }
        submitTagLogin(tagLogin = tagLogin)
    }

    /**
     * Sets the PIN to the digits of [pin], cut to [TagLogin.PIN_LENGTH].
     *
     * @param pin The PIN as typed.
     */
    private fun updatePin(pin: String) {
        val digits = pin.filter { char -> char in '0'..'9' }.take(n = TagLogin.PIN_LENGTH)
        updateState { it.copy(pin = digits) }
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

    /**
     * Logs in with a tag, showing a message telling why when the login fails.
     * The PIN is asked for when the login needs one and none was given, and asked for again after a wrong one.
     * The tag is kept while its PIN is asked for, also when the request got no answer or failed, and dropped otherwise.
     *
     * @param tagLogin The tag to log in with, and its PIN once given.
     * @return The [Job] representing this execution.
     */
    private fun submitTagLogin(tagLogin: TagLogin): Job = launch(id = "submitLogin") {
        Telemetry.info(tag = TAG, message = "Attempting tag login for ${tagLogin.userUuid}")

        updateState { it.copy(loading = true, message = null, messageArgs = persistentListOf()) }
        val result = authenticationUseCases.loginWithTag(tagLogin = tagLogin)
        val pinRequired = when (result) {
            is LoginResult.PinRefused -> result.failure == PinFailure.Required || result.failure is PinFailure.WrongPin
            LoginResult.NoConnection, LoginResult.Failed -> tagLogin.pin != null
            else -> false
        }
        val [message, args] = result.toTagMessage()
        updateState {
            it.copy(
                loading = false,
                tag = it.tag.takeIf { pinRequired },
                pinRequired = pinRequired,
                pin = "",
                message = message,
                messageArgs = args
            )
        }

        Telemetry.info(tag = TAG, message = "Tag login finished")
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

        LoginResult.MethodNotAllowed -> "login_method_not_allowed" to persistentListOf()
        is LoginResult.PinRefused -> "login_failed" to persistentListOf()
        LoginResult.TooManyAttempts -> "login_too_many_attempts" to persistentListOf()
        LoginResult.NoConnection -> "login_no_connection" to persistentListOf()
        LoginResult.Failed -> "login_failed" to persistentListOf()
    }

    /**
     * Maps the result of a login with a tag to the translation key of the message telling the user why the login failed, and the arguments it is formatted with.
     *
     * @receiver The result of the login.
     * @return The translation key, or `null` for [LoginResult.Success] and for a PIN that is asked for, and its arguments.
     */
    private fun LoginResult.toTagMessage(): Pair<String?, ImmutableList<String>> = when (this) {
        LoginResult.WrongCredentials -> "login_tag_rejected" to persistentListOf()
        LoginResult.PasswordChangeRequired -> "login_tag_password_reset" to persistentListOf()
        LoginResult.TooManyAttempts -> "login_tag_locked" to persistentListOf()
        LoginResult.NoConnection -> "login_tag_no_connection" to persistentListOf()
        is LoginResult.PinRefused -> when (val failure = failure) {
            PinFailure.Required -> null to persistentListOf()
            PinFailure.NotSet -> "login_pin_not_set" to persistentListOf()
            is PinFailure.WrongPin -> "login_pin_wrong" to persistentListOf(failure.remainingAttempts.toString())
            PinFailure.Invalid, PinFailure.RequiredByTier, PinFailure.NoTag -> "login_failed" to persistentListOf()
        }

        else -> toMessage()
    }

    companion object {
        private const val TAG = "LoginScreenStore"
    }
}
