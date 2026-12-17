package com.app.builder.ui.navigation.login

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.domain.TagLogin

/** Actions supported by the Login Screen. */
sealed interface LoginScreenAction {
    /**
     * Updates the username input field.
     *
     * @param username The new username value.
     */
    data class UpdateUsername(val username: String): LoginScreenAction
    /**
     * Updates the password input field.
     *
     * @param password The new password value.
     */
    data class UpdatePassword(val password: String): LoginScreenAction {
        /**
         * Returns a string representation of the action with the password masked.
         *
         * @return A sanitized string excluding the raw password value.
         */
        override fun toString(): String = "UpdatePassword(password=********)"
    }
    /**
     * Updates the new password input field, shown while the password is a temporary one.
     *
     * @param newPassword The new password value.
     */
    data class UpdateNewPassword(val newPassword: String): LoginScreenAction {
        /**
         * Returns a string representation of the action with the password masked.
         *
         * @return A sanitized string excluding the raw password value.
         */
        override fun toString(): String = "UpdateNewPassword(newPassword=********)"
    }
    /**
     * Updates the confirmation of the new password, shown while the password is a temporary one.
     *
     * @param confirmPassword The new confirmation value.
     */
    data class UpdateConfirmPassword(val confirmPassword: String): LoginScreenAction {
        /**
         * Returns a string representation of the action with the password masked.
         *
         * @return A sanitized string excluding the raw password value.
         */
        override fun toString(): String = "UpdateConfirmPassword(confirmPassword=********)"
    }
    /**
     * Logs in with a tag that was tapped, asking for its PIN when the login needs one. Ignored while another user is logged in on this device.
     *
     * @param userUuid The unique identifier of the user the tag belongs to.
     * @param secret The secret stored on the tag.
     */
    data class LoginWithTag(val userUuid: Uuid, val secret: String): LoginScreenAction {
        /**
         * Returns a string representation of the action with the secret masked.
         *
         * @return A sanitized string excluding the raw secret value.
         */
        override fun toString(): String = "LoginWithTag(userUuid=$userUuid, secret=********)"
    }
    /**
     * Updates the PIN input field, shown while [LoginScreenState.pinRequired], keeping only digits up to the length of a PIN.
     *
     * @param pin The new PIN value.
     */
    data class UpdatePin(val pin: String): LoginScreenAction {
        /**
         * Returns a string representation of the action with the PIN masked.
         *
         * @return A sanitized string excluding the raw PIN value.
         */
        override fun toString(): String = "UpdatePin(pin=********)"
    }
    /** Drops the tag that was tapped, going back to the username and password. */
    data object CancelTagLogin: LoginScreenAction
    /** Triggers the login submission process: with the tag and its PIN while [LoginScreenState.pinRequired], otherwise with the username and password, replacing the temporary password first while one has to be replaced. */
    data object Submit: LoginScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: LoginScreenAction
}

/**
 * State of the Login Screen.
 *
 * @property loading Whether a login request is currently in flight.
 * @property username Username input field value.
 * @property password Password input field value, the temporary password while [passwordChangeRequired].
 * @property passwordChangeRequired Whether the server asked for the temporary password to be replaced before logging in. Changing the username clears it.
 * @property newPassword New password input field value, shown while [passwordChangeRequired].
 * @property confirmPassword Confirmation of [newPassword], shown while [passwordChangeRequired].
 * @property tag The tag that was tapped and is logging in, without a PIN, or null when none is.
 * @property pinRequired Whether the login with [tag] needs a PIN, which the screen asks for in place of the username and password.
 * @property pin PIN input field value, shown while [pinRequired].
 * @property message Translation key of the message shown to the user, or null when there is nothing to report.
 * @property messageArgs The arguments [message] is formatted with.
 */
data class LoginScreenState(
    val loading: Boolean = false,
    val username: String = "",
    val password: String = "",
    val passwordChangeRequired: Boolean = false,
    val newPassword: String = "",
    val confirmPassword: String = "",
    val tag: TagLogin? = null,
    val pinRequired: Boolean = false,
    val pin: String = "",
    val message: String? = null,
    val messageArgs: ImmutableList<String> = persistentListOf(),
) {
    /**
     * Returns a string representation of the state with the passwords, the secret of the tag and the PIN masked.
     *
     * @return A sanitized string excluding the raw password, secret and PIN values.
     */
    override fun toString(): String =
        "LoginScreenState(" +
                "loading=$loading, " +
                "username=$username, " +
                "password=********, " +
                "passwordChangeRequired=$passwordChangeRequired, " +
                "newPassword=********, " +
                "confirmPassword=********, " +
                "tag=$tag, " +
                "pinRequired=$pinRequired, " +
                "pin=********, " +
                "message=$message, " +
                "messageArgs=$messageArgs" +
                ")"
}
