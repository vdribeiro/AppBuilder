package com.app.builder.ui.navigation.push

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.push.PushUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.push.PushPayload
import com.app.builder.ui.feature.push.PushPayloadType
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.toUserItem
import com.app.builder.ui.store.Store

/**
 * Store backing the push notification screen, loading the available users to target and sending the composed Push Payloads.
 *
 * @param state The initial [PushScreenState].
 * @property pushUseCases The use cases used to send push payloads.
 * @property userUseCases The use cases used to observe the list of users available as recipients.
 * @property authenticationUseCases The use cases used to observe whether the current user can send to selected users and to all users.
 */
class PushScreenStore(
    state: PushScreenState,
    private val pushUseCases: PushUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
): Store<PushScreenState, PushScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: PushScreenState, action: PushScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is PushScreenAction.SelectType -> updateState { it.copy(type = action.type, sent = null) }
            is PushScreenAction.ToggleBroadcast -> if (state.sendable && state.broadcastable) updateState { it.copy(broadcast = action.value) }
            is PushScreenAction.ToggleUser -> toggleUser(state = state, action = action)
            is PushScreenAction.UpdateTitle -> updateState { it.copy(notificationTitle = action.value) }
            is PushScreenAction.UpdateDescription -> updateState { it.copy(notificationDescription = action.value) }
            PushScreenAction.Send -> if (state.type == PushPayloadType.RESET) updateState { it.copy(confirmingReset = true) } else send(state = state)
            PushScreenAction.ConfirmReset -> send(state = state)
            PushScreenAction.DismissReset -> updateState { it.copy(confirmingReset = false) }
        }
    }

    /**
     * Observes the list of users, mapped to [UserItem]s, and whether the current user can send a push to selected users and to all users.
     * When only one of the two is granted, the broadcast switch is set to it.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        userUseCases.observeUsers().observe(id = "users") { users ->
            val persistentUsers = users.map { it.toUserItem() }.toPersistentList()
            updateState { it.copy(users = persistentUsers) }
        }

        authenticationUseCases.observeCurrentAccount().observe(id = "current_account") { account ->
            val sendable = account?.hasPermission(permissionType = PermissionType.PUSH, action = PermissionAction.SEND) ?: false
            val broadcastable = account?.hasPermission(permissionType = PermissionType.PUSH, action = PermissionAction.BROADCAST) ?: false
            updateState { it.copy(sendable = sendable, broadcastable = broadcastable, broadcast = if (sendable && broadcastable) it.broadcast else broadcastable) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Adds or removes [action]'s user from the current selection, depending on whether it was already selected.
     *
     * @param state The current state.
     * @param action The [PushScreenAction.ToggleUser] action.
     * @return The [Job] representing this execution.
     */
    private fun toggleUser(state: PushScreenState, action: PushScreenAction.ToggleUser): Job = launch(id = "toggleUser") {
        val filteredList = state.selectedUsers.filterNot { item -> item.user.uuid == action.user.user.uuid }
        val usersList = if (filteredList.size == state.selectedUsers.size) state.selectedUsers + action.user else filteredList
        val selectedUsers = usersList.toPersistentList()
        updateState { it.copy(selectedUsers = selectedUsers) }
    }

    /**
     * Builds the push payload(s) from [state] and sends them one by one, tracking how many succeeded.
     *
     * @param state The current state.
     * @return The [Job] representing this execution.
     */
    private fun send(state: PushScreenState): Job = launch(id = "send") {
        Telemetry.info(tag = TAG, message = "Send: type=${state.type}, broadcast=${state.broadcast}, selectedUsers=${state.selectedUsers.map { it.user.uuid }}, title=${state.notificationTitle}, description=${state.notificationDescription}")

        if (if (state.broadcast) !state.broadcastable else !state.sendable) return@launch

        val payloads = state.toPushPayloads()

        updateState { it.copy(confirmingReset = false, sending = true, sent = null) }

        var count = 0
        payloads.forEach { if (pushUseCases.push(pushPayload = it)) count++ }
        updateState { it.copy(sending = false, sent = count) }

        Telemetry.info(tag = TAG, message = "Sent $count payloads")
    }

    /**
     * Converts this state into the [PushPayload]s of each targeted recipient:
     * the broadcast payloads when [broadcast] is set, or the payloads of each selected user otherwise.
     *
     * @return The list of payloads to send.
     */
    private fun PushScreenState.toPushPayloads(): List<PushPayload> =
        if (broadcast) toPushPayloads(userUuid = null) else {
            selectedUsers.flatMap { item -> toPushPayloads(userUuid = item.user.uuid) }
        }

    /**
     * Maps this state's selected [type] to the matching [PushPayload]s for the given [userUuid].
     *
     * @param userUuid The recipient's UUID, or `null` to target all users.
     * @return The built [PushPayload]s.
     */
    private fun PushScreenState.toPushPayloads(userUuid: Uuid?): List<PushPayload> = when (type) {
        PushPayloadType.NOTIFICATION -> listOf(PushPayload.Notification(userUuid = userUuid, title = notificationTitle, description = notificationDescription))
        PushPayloadType.SYNC -> listOf(PushPayload.Sync(userUuid = userUuid))
        PushPayloadType.RESET -> listOf(PushPayload.Reset(userUuid = userUuid))
    }

    companion object {
        private const val TAG = "PushScreenStore"
    }
}