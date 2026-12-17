package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.LoginMethod
import com.app.builder.domain.PinFailure
import com.app.builder.domain.TagLogin
import com.app.builder.domain.TagLoginTier
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.authentication.PasswordResult
import com.app.builder.domain.gateway.authentication.PinResult
import com.app.builder.ui.feature.account.toMessage
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the Change PIN Screen, observing the current user's account and handling the password and PIN updates, the PIN change submission and the PIN removal.
 *
 * @param state Initial Change PIN Screen state.
 * @property router The router used for navigation.
 * @property authenticationUseCases Use cases used to observe the current user's account and change its PIN.
 */
class ChangePinScreenStore(
    state: ChangePinScreenState,
    private val router: Router,
    private val authenticationUseCases: AuthenticationUseCases
): Store<ChangePinScreenState, ChangePinScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: ChangePinScreenState, action: ChangePinScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is ChangePinScreenAction.UpdatePassword -> updateState { it.copy(password = action.password) }
            is ChangePinScreenAction.UpdateCurrentPin -> updateState { it.copy(currentPin = action.pin.toPin()) }
            is ChangePinScreenAction.UpdatePin -> updateState { it.copy(pin = action.pin.toPin()) }
            is ChangePinScreenAction.UpdateConfirmPin -> updateState { it.copy(confirmPin = action.pin.toPin()) }
            ChangePinScreenAction.Submit -> if (state.pin.length == TagLogin.PIN_LENGTH && state.confirmPin == state.pin) change(state = state, pin = state.pin)
            ChangePinScreenAction.Remove -> if (state.removable) change(state = state, pin = null)
            ChangePinScreenAction.DismissMessage -> updateState { it.copy(message = null, messageArgs = persistentListOf()) }
        }
    }

    /**
     * Observes the current user's account.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        authenticationUseCases.observeCurrentAccount().observe(id = "current_account") { account ->
            val pinSet = account?.pinSetAt != null
            updateState {
                it.copy(
                    userUuid = account?.userUuid,
                    passwordAllowed = account == null || LoginMethod.PASSWORD in account.loginMethods,
                    pinSet = pinSet,
                    removable = pinSet && account.minTagLoginTier == TagLoginTier.TAG
                )
            }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Sets or removes the PIN of the current user when the change is proven, with the password or the current PIN, then leaves the screen.
     * The screen stays open with a message telling why when the change fails.
     *
     * @param state Change PIN Screen state at the time the change was requested.
     * @param pin The PIN to change to, or `null` to remove it.
     * @return The [Job] representing this execution.
     */
    private fun change(state: ChangePinScreenState, pin: String?): Job = launch(id = "change", replace = false) {
        val userUuid = state.userUuid ?: return@launch
        if (!state.proven) return@launch
        Telemetry.info(tag = TAG, message = "Changing the PIN of user $userUuid")

        updateState { it.copy(loading = true, message = null, messageArgs = persistentListOf()) }
        val result = authenticationUseCases.changePin(
            userUuid = userUuid,
            password = state.password.takeIf { state.passwordAllowed },
            currentPin = state.currentPin.takeIf { !state.passwordAllowed && state.pinSet },
            pin = pin
        )
        when (result) {
            PinResult.Success -> router.back()

            else -> {
                val [message, messageArgs] = result.toMessage()
                updateState { it.copy(loading = false, currentPin = "", message = message, messageArgs = messageArgs) }
            }
        }

        Telemetry.info(tag = TAG, message = "PIN change finished: $result")
    }

    /**
     * Keeps the digits of this text, up to the length of a PIN.
     *
     * @return The PIN typed so far.
     */
    private fun String.toPin(): String = filter { it in '0'..'9' }.take(n = TagLogin.PIN_LENGTH)

    companion object {
        private const val TAG = "ChangePinScreenStore"
    }
}

/**
 * Maps the result of a PIN change to the translation key of the message telling the user why it failed, and the arguments it is formatted with.
 *
 * @receiver The result of the PIN change.
 * @return The translation key and its arguments.
 */
private fun PinResult.toMessage(): Pair<String, ImmutableList<String>> = when (this) {
    PinResult.Success, PinResult.Failed -> "change_pin_failed" to persistentListOf()
    PinResult.Locked -> "change_pin_locked" to persistentListOf()
    PinResult.SessionEnded -> PasswordResult.SessionEnded.toMessage(fallback = "change_pin_failed")
    is PinResult.PasswordRefused -> PasswordResult.Refused(failure = failure).toMessage(fallback = "change_pin_failed")
    is PinResult.PinRefused -> when (val failure = failure) {
        PinFailure.RequiredByTier -> "change_pin_required" to persistentListOf()
        PinFailure.NoTag -> "change_pin_no_tag" to persistentListOf()
        is PinFailure.WrongPin -> "login_pin_wrong" to persistentListOf(failure.remainingAttempts.toString())
        PinFailure.Invalid, PinFailure.Required, PinFailure.NotSet -> "change_pin_invalid" to persistentListOf(TagLogin.PIN_LENGTH.toString())
    }
}
