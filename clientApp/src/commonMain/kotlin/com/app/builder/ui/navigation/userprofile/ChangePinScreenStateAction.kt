package com.app.builder.ui.navigation.userprofile

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.domain.TagLogin

/** Actions supported by the Change PIN Screen. */
sealed interface ChangePinScreenAction {
    /**
     * Updates the password input field.
     *
     * @param password The new password value.
     */
    data class UpdatePassword(val password: String): ChangePinScreenAction {
        /**
         * Returns a string representation of the action with the password masked.
         *
         * @return A sanitized string excluding the raw password value.
         */
        override fun toString(): String = "UpdatePassword(password=********)"
    }
    /**
     * Updates the current PIN input field, keeping only digits up to the length of a PIN.
     *
     * @param pin The new current PIN value.
     */
    data class UpdateCurrentPin(val pin: String): ChangePinScreenAction {
        /**
         * Returns a string representation of the action with the PIN masked.
         *
         * @return A sanitized string excluding the raw PIN value.
         */
        override fun toString(): String = "UpdateCurrentPin(pin=********)"
    }
    /**
     * Updates the new PIN input field, keeping only digits up to the length of a PIN.
     *
     * @param pin The new PIN value.
     */
    data class UpdatePin(val pin: String): ChangePinScreenAction {
        /**
         * Returns a string representation of the action with the PIN masked.
         *
         * @return A sanitized string excluding the raw PIN value.
         */
        override fun toString(): String = "UpdatePin(pin=********)"
    }
    /**
     * Updates the new PIN confirmation input field, keeping only digits up to the length of a PIN.
     *
     * @param pin The new confirmation value.
     */
    data class UpdateConfirmPin(val pin: String): ChangePinScreenAction {
        /**
         * Returns a string representation of the action with the PIN masked.
         *
         * @return A sanitized string excluding the raw PIN value.
         */
        override fun toString(): String = "UpdateConfirmPin(pin=********)"
    }
    /** Triggers the PIN change submission process. */
    data object Submit: ChangePinScreenAction
    /** Removes the PIN of the account, while [ChangePinScreenState.removable]. */
    data object Remove: ChangePinScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: ChangePinScreenAction
}

/**
 * State of the Change PIN Screen.
 *
 * @property userUuid Unique identifier of the current user, or `null` when no user is authenticated.
 * @property passwordAllowed Whether the account of the current user can log in with its password, which then proves the change. Otherwise its current PIN does, while it has one.
 * @property pinSet Whether the account of the current user has a PIN.
 * @property removable Whether the PIN can be removed: the account has one and its minimum tier doesn't require it.
 * @property loading Whether a PIN change request is currently in flight.
 * @property password Password input field value.
 * @property currentPin Current PIN input field value.
 * @property pin New PIN input field value.
 * @property confirmPin New PIN confirmation input field value.
 * @property message Translation key of the message shown to the user, or null when there is nothing to report.
 * @property messageArgs Arguments the message is formatted with.
 */
data class ChangePinScreenState(
    val userUuid: Uuid? = null,
    val passwordAllowed: Boolean = true,
    val pinSet: Boolean = false,
    val removable: Boolean = false,
    val loading: Boolean = false,
    val password: String = "",
    val currentPin: String = "",
    val pin: String = "",
    val confirmPin: String = "",
    val message: String? = null,
    val messageArgs: ImmutableList<String> = persistentListOf(),
) {
    /** Whether the change is proven: with the password when [passwordAllowed], otherwise with the complete current PIN while [pinSet], and with nothing when the account has neither. */
    val proven: Boolean
        get() = when {
            passwordAllowed -> password.isNotBlank()
            pinSet -> currentPin.length == TagLogin.PIN_LENGTH
            else -> true
        }

    /**
     * Returns a string representation of the state with the password and the PINs masked.
     *
     * @return A sanitized string excluding the raw password and PIN values.
     */
    override fun toString(): String =
        "ChangePinScreenState(" +
                "userUuid=$userUuid, " +
                "passwordAllowed=$passwordAllowed, " +
                "pinSet=$pinSet, " +
                "removable=$removable, " +
                "loading=$loading, " +
                "password=********, " +
                "currentPin=********, " +
                "pin=********, " +
                "confirmPin=********, " +
                "message=$message, " +
                "messageArgs=$messageArgs" +
                ")"
}
