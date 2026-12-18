package com.app.builder.ui.navigation.timepunch

import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.gateway.timepunch.TimePunchUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.ui.feature.timepunch.TimePunchItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the Time Punch Detail Screen, observing the time punch and the usernames while viewing it, and applying, saving and discarding edits while editing it.
 *
 * @param state Initial Time Punch Detail Screen state.
 * @property router The router used for navigation.
 * @property timePunchUseCases Use cases used to observe and save the time punch.
 * @property userUseCases Use cases used to observe the users that punched the clock.
 * @property deviceLocationUseCases Use cases used to observe the device location recorded with the time punch.
 * @property authenticationUseCases Use cases used to observe the current user.
 * @property timePunchUuid UUID of the time punch being displayed.
 * @property new Whether the time punch is new and not stored yet, starting it in edit mode.
 */
class TimePunchDetailScreenStore(
    state: TimePunchDetailScreenState,
    private val router: Router,
    private val timePunchUseCases: TimePunchUseCases,
    private val userUseCases: UserUseCases,
    private val deviceLocationUseCases: DeviceLocationUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val timePunchUuid: String,
    private val new: Boolean = false
): Store<TimePunchDetailScreenState, TimePunchDetailScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Starts a [new] time punch of the current user in edit mode, then observes the usernames, the time punch with [timePunchUuid], ignoring its changes while it's being edited,
     * and the device location recorded with the stored time punch.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = timePunchUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid time punch uuid")
            return@launch
        }

        val currentUserFlow = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        combine(
            flow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList()),
            flow2 = currentUserFlow
        ) { users, currentUser ->
            (users + listOfNotNull(currentUser)).associate { it.uuid to it.name }.toImmutableMap()
        }.observe(id = "userNames") { userNames ->
            updateState { it.copy(userNames = userNames).refreshed() }
        }

        authenticationUseCases.observeCurrentAccount().observe(id = "currentAccount") { account ->
            val userPickable = account?.hasPermission(permissionType = PermissionType.TIME_PUNCH, action = if (new) PermissionAction.CREATE else PermissionAction.EDIT) ?: false
            updateState { it.copy(userPickable = userPickable) }
        }

        if (new) {
            val userUuid = currentUserFlow.first { it != null }?.uuid ?: return@launch
            updateState { it.copy(editing = true, new = true).withTimePunch(timePunch = TimePunch(uuid = uuid, userUuid = userUuid)) }
        }

        val timePunchFlow = timePunchUseCases.observeTimePunch(uuid = uuid).toStateFlow(initialValue = null)
        timePunchFlow.observe(id = "timePunch") { timePunch ->
            updateState { if (it.editing) it else it.withTimePunch(timePunch = timePunch) }
        }

        timePunchFlow
            .map { it?.deviceLocationUuid }
            .distinctUntilChanged()
            .flatMapLatest { deviceLocationUuid -> deviceLocationUuid?.let { deviceLocationUseCases.observeDeviceLocation(uuid = it) } ?: flowOf(value = null) }
            .observe(id = "deviceLocation") { deviceLocation ->
                updateState { it.copy(deviceLocation = deviceLocation).refreshed() }
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: TimePunchDetailScreenState, action: TimePunchDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is TimePunchDetailScreenAction.ChangeTime -> updateState { it.edited { timePunch -> timePunch.copy(time = action.time) } }
            is TimePunchDetailScreenAction.ChangeUser -> if (state.userPickable) updateState { it.edited { timePunch -> timePunch.copy(userUuid = action.userUuid) } }
            TimePunchDetailScreenAction.Edit -> updateState { it.copy(editing = true) }
            TimePunchDetailScreenAction.Save -> save(state = state)
            TimePunchDetailScreenAction.Cancel -> cancel(state = state)
            TimePunchDetailScreenAction.Delete -> delete(state = state)
            TimePunchDetailScreenAction.Restore -> restore(state = state)
            TimePunchDetailScreenAction.OpenDeviceLocation -> openDeviceLocation(state = state)
        }
    }

    /**
     * Saves the edited time punch and stops editing it.
     *
     * @param state Time Punch Detail Screen state at the time the save was requested.
     * @return The [Job] representing this execution.
     */
    private fun save(state: TimePunchDetailScreenState): Job = launch(id = "save") {
        val timePunch = state.item?.timePunch?.copy(modifiedAt = now()) ?: return@launch
        timePunchUseCases.upsertTimePunch(timePunch = timePunch)
        updateState { it.copy(editing = false, new = false).withTimePunch(timePunch = timePunch) }
    }

    /**
     * Discards the edits, then reloads the stored time punch and stops editing it, or leaves the screen when the time punch is new.
     *
     * @param state Time Punch Detail Screen state at the time the cancel was requested.
     * @return The [Job] representing this execution.
     */
    private fun cancel(state: TimePunchDetailScreenState): Job = launch(id = "cancel") {
        if (state.new) {
            router.back()
            return@launch
        }
        val timePunch = state.item?.let { timePunchUseCases.observeTimePunch(uuid = it.timePunch.uuid).firstOrNull() }
        updateState { it.copy(editing = false).withTimePunch(timePunch = timePunch) }
    }

    /**
     * Soft deletes the time punch by setting its deletion and modification times, then leaves the screen.
     *
     * @param state Time Punch Detail Screen state at the time the delete was requested.
     * @return The [Job] representing this execution.
     */
    private fun delete(state: TimePunchDetailScreenState): Job = launch(id = "delete") {
        val now = now()
        val timePunch = state.item?.timePunch?.copy(deletedAt = now, modifiedAt = now)
        timePunch?.let { timePunchUseCases.upsertTimePunch(timePunch = it) }
        router.back()
    }

    /**
     * Clears the deletion of the time punch, so it is active again, and keeps viewing it.
     *
     * @param state Time Punch Detail Screen state at the time the restore was requested.
     * @return The [Job] representing this execution.
     */
    private fun restore(state: TimePunchDetailScreenState): Job = launch(id = "restore") {
        val timePunch = state.item?.timePunch?.copy(deletedAt = null, modifiedAt = now()) ?: return@launch
        timePunchUseCases.upsertTimePunch(timePunch = timePunch)
        updateState { it.withTimePunch(timePunch = timePunch) }
    }

    /**
     * Navigates to the detail screen of the device location recorded with the time punch.
     *
     * @param state Time Punch Detail Screen state at the time the device location was requested.
     * @return The [Job] representing this execution.
     */
    private fun openDeviceLocation(state: TimePunchDetailScreenState): Job = launch(id = "openDeviceLocation") {
        val deviceLocation = state.deviceLocation ?: return@launch
        router.navigate(screen = Screen.DeviceLocationDetail(uuid = deviceLocation.uuid.toString()))
    }

    /**
     * Applies an edit to the time punch of this state.
     *
     * @param edit Returns the edited time punch.
     * @return This state with the edited time punch, or unchanged when it has no time punch.
     */
    private fun TimePunchDetailScreenState.edited(edit: (TimePunch) -> TimePunch): TimePunchDetailScreenState {
        return item?.let { withTimePunch(timePunch = edit(it.timePunch)) } ?: this
    }

    /**
     * Builds the item of this state again, with the user name and location text of its current time punch.
     *
     * @return This state with its item built again.
     */
    private fun TimePunchDetailScreenState.refreshed(): TimePunchDetailScreenState = withTimePunch(timePunch = item?.timePunch)

    /**
     * Sets the time punch of this state, naming its user from [TimePunchDetailScreenState.userNames]
     * and showing its location as the coordinates of [TimePunchDetailScreenState.deviceLocation], or as the UUID of its device location when there are none.
     *
     * @param timePunch The time punch, or `null` for none.
     * @return This state with the item of the time punch.
     */
    private fun TimePunchDetailScreenState.withTimePunch(timePunch: TimePunch?): TimePunchDetailScreenState = copy(
        item = timePunch?.let {
            TimePunchItem(
                timePunch = it,
                userName = userNames[it.userUuid],
                location = deviceLocation?.let { location -> "${location.latitude}, ${location.longitude}" } ?: it.deviceLocationUuid?.toString()
            )
        }
    )

    companion object {
        private const val TAG = "TimePunchDetailScreenStore"
    }
}
