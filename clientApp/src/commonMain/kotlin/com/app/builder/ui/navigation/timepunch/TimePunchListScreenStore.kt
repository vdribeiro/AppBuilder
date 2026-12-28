package com.app.builder.ui.navigation.timepunch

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
import com.app.builder.domain.gateway.timepunch.TimePunchUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.ui.feature.timepunch.filtered
import com.app.builder.ui.feature.timepunch.named
import com.app.builder.ui.feature.timepunch.toTimePunchProperties
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

/**
 * Store backing the time punch list, combining time punches with their users and the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial time punch list state.
 * @property router The router used for navigation.
 * @property timePunchUseCases Use cases used to observe and create time punches.
 * @property deviceLocationUseCases Use cases used to store the location of this device recorded with a punch.
 * @property userUseCases Use cases used to observe the users that punched the clock.
 * @property authenticationUseCases Use cases used to observe the current user.
 * @property lastKnownLocation Returns the last known location of this device, or `null` when there is none.
 */
class TimePunchListScreenStore(
    state: TimePunchListScreenState,
    private val router: Router,
    private val timePunchUseCases: TimePunchUseCases,
    private val deviceLocationUseCases: DeviceLocationUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val lastKnownLocation: suspend () -> DeviceLocationFix? = ::getLastKnownLocation
): Store<TimePunchListScreenState, TimePunchListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: TimePunchListScreenState, action: TimePunchListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is TimePunchListScreenAction.SelectTimePunch -> selectTimePunch(action = action)
            TimePunchListScreenAction.Punch -> punch(state = state)
            TimePunchListScreenAction.SyncTimePunches -> syncTimePunches()
        }
    }

    /**
     * Observes the current user, whether its account can create time punches and device locations, and the time punches, and keeps the displayed list in sync.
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
            val punchable = account?.hasPermission(permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.CREATE, scope = PermissionScope.MINE) ?: false
            val locationRecordable = account?.hasPermission(permissionType = PermissionType.DEVICE_LOCATION, action = PermissionAction.CREATE, scope = PermissionScope.MINE) ?: false
            updateState { it.copy(punchable = punchable, locationRecordable = locationRecordable) }
        }

        val timePunchesFlow = timePunchUseCases.observeTimePunches().toStateFlow(initialValue = emptyList())
        val usersFlow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList())
        val actionBarDataFlow = AppFile.timePunchPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow { (router.backStack.lastOrNull { it is Screen.TimePunchDetail } as? Screen.TimePunchDetail)?.uuid }
            .distinctUntilChanged()
        launch(id = "selectedTimePunch") {
            selectedUuidFlow.collect { uuid -> updateState { it.copy(openTimePunchUuid = uuid, selectedTimePunchUuid = uuid ?: it.selectedTimePunchUuid) } }
        }

        val namedTimePunchesFlow = combine(
            flow = timePunchesFlow,
            flow2 = usersFlow,
            flow3 = currentUserFlow
        ) { timePunches, users, currentUser ->
            timePunches.named(users = users, currentUser = currentUser)
        }

        combine(
            flow = namedTimePunchesFlow,
            flow2 = actionBarDataFlow,
            flow3 = currentUserFlow,
        ) { timePunches, actionBarData, currentUser ->
            Triple(first = timePunches, second = actionBarData, third = currentUser)
        }.mapLatest { [timePunches, actionBarData, currentUser] ->
            timePunches.filtered(actionBarData = actionBarData, userUuid = currentUser?.uuid).toPersistentList() to actionBarData.visibleProperties.toTimePunchProperties()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterTimePunches") { [timePunches, visibleProperties] ->
                updateState { it.copy(timePunches = timePunches, visibleProperties = visibleProperties) }
                AppFile.timePunchPreferences.saveCount(count = timePunches.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Navigates to the detail screen of the selected time punch.
     *
     * @param action Action carrying the UUID of the selected time punch.
     * @return The [Job] representing this execution.
     */
    private fun selectTimePunch(action: TimePunchListScreenAction.SelectTimePunch): Job = launch(id = "selectTimePunch") {
        router.navigate(screen = Screen.TimePunchDetail(uuid = action.timePunchUuid), option = Router.NavOption.REPLACE_LAST)
    }

    /**
     * Requests a time punches sync, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun syncTimePunches(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "syncTimePunches") {
            timePunchUseCases.syncTimePunches()
        }
    }

    /**
     * Creates a manual time punch at the current time for the current user, together with the last known location of this device when there is one and the user can create device locations, and marks the punch as the selected one.
     *
     * @param state Time punch list state at the time the punch was requested.
     * @return The [Job] representing this execution.
     */
    private fun punch(state: TimePunchListScreenState): Job = launch(id = "punch") {
        val userUuid = state.userUuid ?: return@launch
        if (!state.punchable) return@launch
        val deviceLocation = if (state.locationRecordable) lastKnownLocation()?.toDeviceLocation(userUuid = userUuid) else null
        val timePunch = TimePunch(userUuid = userUuid, deviceLocationUuid = deviceLocation?.uuid)
        timePunchUseCases.upsertTimePunch(timePunch = timePunch)
        updateState { it.copy(selectedTimePunchUuid = timePunch.uuid.toString()) }
        deviceLocation?.let { deviceLocationUseCases.upsertDeviceLocation(deviceLocation = it) }
    }

    companion object {
        private const val TAG = "TimePunchListScreenStore"
    }
}
