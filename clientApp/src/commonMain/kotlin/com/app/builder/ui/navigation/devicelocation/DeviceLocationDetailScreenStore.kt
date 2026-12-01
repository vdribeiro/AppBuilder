package com.app.builder.ui.navigation.devicelocation

import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.DeviceLocation
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the Device Location Detail Screen, observing the device location and the usernames while viewing it, and applying, saving and discarding edits while editing it.
 *
 * @param state Initial Device Location Detail Screen state.
 * @property router The router used for navigation.
 * @property deviceLocationUseCases Use cases used to observe and save the device location.
 * @property userUseCases Use cases used to observe the users of the devices.
 * @property authenticationUseCases Use cases used to observe the current user.
 * @property deviceLocationUuid UUID of the device location being displayed.
 */
class DeviceLocationDetailScreenStore(
    state: DeviceLocationDetailScreenState,
    private val router: Router,
    private val deviceLocationUseCases: DeviceLocationUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val deviceLocationUuid: String
): Store<DeviceLocationDetailScreenState, DeviceLocationDetailScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Observes the user names and the device location with [deviceLocationUuid], ignoring its changes while it's being edited.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = deviceLocationUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid device location uuid")
            return@launch
        }

        combine(
            flow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList()),
            flow2 = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        ) { users, currentUser ->
            (users + listOfNotNull(currentUser)).associate { it.uuid to it.name }.toImmutableMap()
        }.observe(id = "userNames") { userNames ->
            updateState { it.copy(userNames = userNames) }
        }

        deviceLocationUseCases.observeDeviceLocation(uuid = uuid).observe(id = "deviceLocation") { deviceLocation ->
            updateState { if (it.editing) it else it.showing(deviceLocation = deviceLocation) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: DeviceLocationDetailScreenState, action: DeviceLocationDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is DeviceLocationDetailScreenAction.ChangeDeviceTime -> updateState { it.copy(deviceLocation = it.deviceLocation?.copy(deviceTime = action.deviceTime)) }
            is DeviceLocationDetailScreenAction.ChangeUser -> updateState { it.copy(deviceLocation = it.deviceLocation?.copy(userUuid = action.userUuid)) }
            is DeviceLocationDetailScreenAction.ChangeLatitude -> updateState { it.copy(latitude = action.latitude) }
            is DeviceLocationDetailScreenAction.ChangeLongitude -> updateState { it.copy(longitude = action.longitude) }
            DeviceLocationDetailScreenAction.Edit -> updateState { it.copy(editing = true) }
            DeviceLocationDetailScreenAction.Save -> save(state = state)
            DeviceLocationDetailScreenAction.Cancel -> cancel(state = state)
            DeviceLocationDetailScreenAction.Delete -> delete(state = state)
            DeviceLocationDetailScreenAction.Restore -> restore(state = state)
        }
    }

    /**
     * Saves the edited device location with the typed coordinates and stops editing it, unless a coordinate is invalid.
     *
     * @param state Device Location Detail Screen state at the time the save was requested.
     * @return The [Job] representing this execution.
     */
    private fun save(state: DeviceLocationDetailScreenState): Job = launch(id = "save") {
        if (state.latitudeError || state.longitudeError) return@launch
        val deviceLocation = state.deviceLocation?.copy(
            modifiedAt = now(),
            latitude = state.latitude.toDoubleOrNull() ?: return@launch,
            longitude = state.longitude.toDoubleOrNull() ?: return@launch
        ) ?: return@launch
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deviceLocation)
        updateState { it.showing(deviceLocation = deviceLocation).copy(editing = false) }
    }

    /**
     * Discards the edits, then reloads the stored device location and stops editing it.
     *
     * @param state Device Location Detail Screen state at the time the cancel was requested.
     * @return The [Job] representing this execution.
     */
    private fun cancel(state: DeviceLocationDetailScreenState): Job = launch(id = "cancel") {
        val deviceLocation = state.deviceLocation?.let { deviceLocationUseCases.observeDeviceLocation(uuid = it.uuid).firstOrNull() }
        updateState { it.showing(deviceLocation = deviceLocation).copy(editing = false) }
    }

    /**
     * Soft deletes the device location by setting its deletion and modification times, then leaves the screen.
     *
     * @param state Device Location Detail Screen state at the time the delete was requested.
     * @return The [Job] representing this execution.
     */
    private fun delete(state: DeviceLocationDetailScreenState): Job = launch(id = "delete") {
        val now = now()
        val deviceLocation = state.deviceLocation?.copy(deletedAt = now, modifiedAt = now)
        deviceLocation?.let { deviceLocationUseCases.upsertDeviceLocation(deviceLocation = it) }
        router.back()
    }

    /**
     * Clears the deletion of the device location, so it is active again, and keeps viewing it.
     *
     * @param state Device Location Detail Screen state at the time the restore was requested.
     * @return The [Job] representing this execution.
     */
    private fun restore(state: DeviceLocationDetailScreenState): Job = launch(id = "restore") {
        val deviceLocation = state.deviceLocation?.copy(deletedAt = null, modifiedAt = now()) ?: return@launch
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deviceLocation)
        updateState { it.showing(deviceLocation = deviceLocation) }
    }

    /**
     * Shows [deviceLocation], with its coordinates as the typed ones.
     *
     * @param deviceLocation The device location to show, or `null` when there is none.
     * @return The state showing [deviceLocation].
     */
    private fun DeviceLocationDetailScreenState.showing(deviceLocation: DeviceLocation?): DeviceLocationDetailScreenState = copy(
        deviceLocation = deviceLocation,
        latitude = deviceLocation?.latitude?.toString().orEmpty(),
        longitude = deviceLocation?.longitude?.toString().orEmpty()
    )

    companion object {
        private const val TAG = "DeviceLocationDetailScreenStore"
    }
}
