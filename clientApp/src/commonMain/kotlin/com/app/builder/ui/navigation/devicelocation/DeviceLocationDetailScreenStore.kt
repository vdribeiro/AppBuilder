package com.app.builder.ui.navigation.devicelocation

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.feature.devicelocation.DeviceLocationItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the Device Location Detail Screen, observing the device location with the name of its user, and deleting and restoring the device location.
 *
 * @param state Initial Device Location Detail Screen state.
 * @property router The router used for navigation.
 * @property deviceLocationUseCases Use cases used to observe, delete and restore the device location.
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
     * Observes the device location with [deviceLocationUuid], along with the name of its user.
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
            flow = deviceLocationUseCases.observeDeviceLocation(uuid = uuid),
            flow2 = userUseCases.observeUsers().toStateFlow(initialValue = emptyList()),
            flow3 = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        ) { deviceLocation, users, currentUser ->
            deviceLocation?.let { stored ->
                DeviceLocationItem(deviceLocation = stored, userName = (users + listOfNotNull(currentUser)).lastOrNull { it.uuid == stored.userUuid }?.name)
            }
        }.observe(id = "deviceLocation") { item ->
            updateState { it.copy(item = item) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: DeviceLocationDetailScreenState, action: DeviceLocationDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            DeviceLocationDetailScreenAction.Delete -> delete(state = state)
            DeviceLocationDetailScreenAction.Restore -> restore(state = state)
        }
    }

    /**
     * Soft deletes the device location by setting its deletion and modification times, then leaves the screen.
     *
     * @param state Device Location Detail Screen state at the time the delete was requested.
     * @return The [Job] representing this execution.
     */
    private fun delete(state: DeviceLocationDetailScreenState): Job = launch(id = "delete") {
        val now = now()
        val deviceLocation = state.item?.deviceLocation?.copy(deletedAt = now, modifiedAt = now)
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
        val item = state.item ?: return@launch
        val deviceLocation = item.deviceLocation.copy(deletedAt = null, modifiedAt = now())
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deviceLocation)
        updateState { it.copy(item = item.copy(deviceLocation = deviceLocation)) }
    }

    companion object {
        private const val TAG = "DeviceLocationDetailScreenStore"
    }
}
