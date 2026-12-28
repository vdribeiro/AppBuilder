package com.app.builder.ui.navigation.devicelocation

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import androidx.compose.runtime.snapshotFlow
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.devicelocation.getLastKnownLocation
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.gateway.devicelocation.toDeviceLocation
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.ui.feature.devicelocation.DeviceLocationItem
import com.app.builder.ui.feature.devicelocation.filtered
import com.app.builder.ui.feature.devicelocation.named
import com.app.builder.ui.feature.devicelocation.toDeviceLocationProperties
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

/**
 * Store backing the device location list, combining device locations with their users and the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial device location list state.
 * @property router The router used for navigation.
 * @property deviceLocationUseCases Use cases used to observe and record device locations.
 * @property userUseCases Use cases used to observe the users of the devices.
 * @property authenticationUseCases Use cases used to observe the current user.
 * @property lastKnownLocation Returns the last known location of this device, or `null` when there is none.
 */
class DeviceLocationListScreenStore(
    state: DeviceLocationListScreenState,
    private val router: Router,
    private val deviceLocationUseCases: DeviceLocationUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val lastKnownLocation: suspend () -> DeviceLocationFix? = ::getLastKnownLocation
): Store<DeviceLocationListScreenState, DeviceLocationListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: DeviceLocationListScreenState, action: DeviceLocationListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is DeviceLocationListScreenAction.SelectDeviceLocation -> selectDeviceLocation(action = action)
            DeviceLocationListScreenAction.Punch -> punch(state = state)
            DeviceLocationListScreenAction.LocationPermissionDenied -> updateState { it.copy(message = "device_location_permission_denied") }
            DeviceLocationListScreenAction.DismissMessage -> updateState { it.copy(message = null) }
            DeviceLocationListScreenAction.SyncDeviceLocations -> syncDeviceLocations()
        }
    }

    /**
     * Observes the current user and the device locations, and keeps the displayed list in sync.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val currentUserFlow = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        currentUserFlow.observe(id = "currentUser") { user ->
            updateState { it.copy(userUuid = user?.uuid) }
        }
        authenticationUseCases.observeCurrentAccount().observe(id = "currentAccount") { account ->
            val recordable = account?.hasPermission(permissionType = PermissionType.DEVICE_LOCATION, action = PermissionAction.CREATE, scope = PermissionScope.MINE) ?: false
            updateState { it.copy(recordable = recordable) }
        }

        val deviceLocationsFlow = deviceLocationUseCases.observeDeviceLocations().toStateFlow(initialValue = emptyList())
        val usersFlow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList())
        val actionBarDataFlow = AppFile.deviceLocationPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow { (router.backStack.lastOrNull { it is Screen.DeviceLocationDetail } as? Screen.DeviceLocationDetail)?.uuid }
            .distinctUntilChanged()
        launch(id = "selectedDeviceLocation") {
            selectedUuidFlow.collect { uuid -> updateState { it.copy(openDeviceLocationUuid = uuid, selectedDeviceLocationUuid = uuid ?: it.selectedDeviceLocationUuid) } }
        }

        val namedDeviceLocationsFlow = combine(
            flow = deviceLocationsFlow,
            flow2 = usersFlow,
            flow3 = currentUserFlow
        ) { deviceLocations, users, currentUser ->
            deviceLocations.named(users = users, currentUser = currentUser)
        }

        combine(
            flow = namedDeviceLocationsFlow,
            flow2 = actionBarDataFlow,
            flow3 = currentUserFlow,
        ) { deviceLocations, actionBarData, currentUser ->
            Triple(first = deviceLocations, second = actionBarData, third = currentUser)
        }.mapLatest { [deviceLocations, actionBarData, currentUser] ->
            deviceLocations.filtered(actionBarData = actionBarData, userUuid = currentUser?.uuid)
                .map { DeviceLocationItem(deviceLocation = it.deviceLocation, userName = it.userName) }
                .toPersistentList() to actionBarData.visibleProperties.toDeviceLocationProperties()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterDeviceLocations") { [deviceLocations, visibleProperties] ->
                updateState { it.copy(deviceLocations = deviceLocations, visibleProperties = visibleProperties) }
                AppFile.deviceLocationPreferences.saveCount(count = deviceLocations.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Navigates to the detail screen of the selected device location.
     *
     * @param action Action carrying the UUID of the selected device location.
     * @return The [Job] representing this execution.
     */
    private fun selectDeviceLocation(action: DeviceLocationListScreenAction.SelectDeviceLocation): Job = launch(id = "selectDeviceLocation") {
        router.navigate(screen = Screen.DeviceLocationDetail(uuid = action.deviceLocationUuid), option = Router.NavOption.REPLACE_LAST)
    }

    /**
     * Requests a device locations sync, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun syncDeviceLocations(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "syncDeviceLocations") {
            deviceLocationUseCases.syncDeviceLocations()
        }
    }

    /**
     * Stores the last known location of this device for the current user and marks it as the selected one, or shows a message when there is none.
     *
     * @param state Device location list state at the time the location was requested.
     * @return The [Job] representing this execution.
     */
    private fun punch(state: DeviceLocationListScreenState): Job = launch(id = "recordDeviceLocation") {
        val userUuid = state.userUuid ?: return@launch
        if (!state.recordable) return@launch
        val deviceLocation = lastKnownLocation() ?: run {
            updateState { it.copy(message = "device_location_unavailable") }
            return@launch
        }
        val recorded = deviceLocation.toDeviceLocation(userUuid = userUuid)
        deviceLocationUseCases.upsertDeviceLocation(deviceLocation = recorded)
        updateState { it.copy(selectedDeviceLocationUuid = recorded.uuid.toString()) }
    }

    companion object {
        private const val TAG = "DeviceLocationListScreenStore"
    }
}
