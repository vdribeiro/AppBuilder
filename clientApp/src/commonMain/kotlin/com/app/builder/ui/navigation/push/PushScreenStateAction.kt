package com.app.builder.ui.navigation.push

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.ui.feature.push.PushPayloadType
import com.app.builder.ui.feature.user.UserItem

/**
 * State for the push notification screen, holding the payload being composed and its send status.
 *
 * @property type Type of push payload to send.
 * @property broadcast Whether the push is sent to all users or only to [selectedUsers].
 * @property sendable Whether the current user can send a push to selected users.
 * @property broadcastable Whether the current user can send a push to all users.
 * @property users All users available to select as recipients.
 * @property selectedUsers Users currently selected as recipients, when not broadcasting.
 * @property notificationTitle Notification title.
 * @property notificationDescription Notification description.
 * @property confirmingReset Whether the reset confirmation dialog is shown.
 * @property sending Whether a send request is currently in flight.
 * @property sent Number of pushes successfully sent, or `null` if none have been sent yet.
 */
data class PushScreenState(
    val type: PushPayloadType = PushPayloadType.NOTIFICATION,
    val broadcast: Boolean = false,
    val sendable: Boolean = false,
    val broadcastable: Boolean = false,
    val users: ImmutableList<UserItem> = persistentListOf(),
    val selectedUsers: ImmutableList<UserItem> = persistentListOf(),
    val notificationTitle: String = "",
    val notificationDescription: String = "",
    val confirmingReset: Boolean = false,
    val sending: Boolean = false,
    val sent: Int? = null,
)

/** Actions dispatched by the push notification screen UI. */
sealed interface PushScreenAction {
    /**
     * Selects the type of push payload to send.
     *
     * @param type Selected push payload type.
     */
    data class SelectType(val type: PushPayloadType): PushScreenAction
    /**
     * Toggles whether the push is broadcast to all users or sent to selected users only.
     *
     * @param value New broadcast flag value.
     */
    data class ToggleBroadcast(val value: Boolean): PushScreenAction
    /**
     * Toggles whether the given [user] is included among the selected recipients.
     *
     * @param user User whose selection should be toggled.
     */
    data class ToggleUser(val user: UserItem): PushScreenAction
    /**
     * Updates the notification title field.
     *
     * @param value New title value.
     */
    data class UpdateTitle(val value: String): PushScreenAction
    /**
     * Updates the notification description field.
     *
     * @param value New description value.
     */
    data class UpdateDescription(val value: String): PushScreenAction
    /** Sends the composed push payload(s), or shows the reset confirmation dialog when the type is [PushPayloadType.RESET]. */
    data object Send: PushScreenAction
    /** Sends the reset push payload(s) and hides the reset confirmation dialog. */
    data object ConfirmReset: PushScreenAction
    /** Hides the reset confirmation dialog without sending. */
    data object DismissReset: PushScreenAction
}
