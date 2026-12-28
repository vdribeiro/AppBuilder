package com.app.builder.ui.navigation.timepunch

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.gateway.timepunch.Shift
import com.app.builder.domain.gateway.timepunch.TimePunchUseCases
import com.app.builder.domain.gateway.timepunch.toWorkingHours
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.feature.timepunch.ShiftItem
import com.app.builder.ui.feature.timepunch.translationKey
import com.app.builder.ui.store.Store

/**
 * Store backing the Working Hours Report Screen, computing the working hours of the chosen user over the chosen range from the time punches, with the device locations recorded with them.
 * The report is for the current user until another one is chosen.
 *
 * @param state Initial Working Hours Report Screen state.
 * @property timePunchUseCases Use cases used to observe the time punches.
 * @property deviceLocationUseCases Use cases used to observe the device locations recorded with the time punches.
 * @property userUseCases Use cases used to observe the names of the users.
 * @property authenticationUseCases Use cases used to observe the current user.
 */
class WorkingHoursReportScreenStore(
    state: WorkingHoursReportScreenState,
    private val timePunchUseCases: TimePunchUseCases,
    private val deviceLocationUseCases: DeviceLocationUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
): Store<WorkingHoursReportScreenState, WorkingHoursReportScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: WorkingHoursReportScreenState, action: WorkingHoursReportScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is WorkingHoursReportScreenAction.ChangeUser -> updateState { it.copy(userUuid = action.userUuid) }
            is WorkingHoursReportScreenAction.ChangeFrom -> updateState { it.copy(from = action.from) }
            is WorkingHoursReportScreenAction.ChangeTo -> updateState { it.copy(to = action.to) }
            is WorkingHoursReportScreenAction.ChangeMaxShiftHours -> updateState { it.copy(maxShiftHours = action.hours) }
            is WorkingHoursReportScreenAction.ChangeOnlyWarnings -> updateState { it.copy(onlyWarnings = action.onlyWarnings) }
        }
    }

    /**
     * The values the report is computed for.
     *
     * @property userUuid UUID of the user the report is for, or `null` when there is none.
     * @property from Start of the range.
     * @property to End of the range.
     * @property maxShiftHours Longest shift allowed, in hours, or `null` for no limit.
     * @property onlyWarnings Whether only the shifts with warnings are shown.
     */
    private data class Configuration(
        val userUuid: Uuid?,
        val from: Instant,
        val to: Instant,
        val maxShiftHours: Int?,
        val onlyWarnings: Boolean,
    )

    /**
     * Chooses the current user when no user is chosen, then observes the usernames, and computes the report again whenever its configuration, the time punches or the device locations change.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val currentUserFlow = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        val configurationFlow = stateFlow
            .map { Configuration(userUuid = it.userUuid, from = it.from, to = it.to, maxShiftHours = it.maxShiftHours, onlyWarnings = it.onlyWarnings) }
            .distinctUntilChanged()

        combine(
            flow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList()),
            flow2 = currentUserFlow,
            flow3 = configurationFlow.map { it.userUuid }.distinctUntilChanged()
        ) { users, currentUser, userUuid ->
            (users + listOfNotNull(currentUser)).firstOrNull { it.uuid == userUuid }?.name
        }.observe(id = "userName") { userName ->
            updateState { it.copy(userName = userName) }
        }

        combine(
            flow = timePunchUseCases.observeTimePunches().toStateFlow(initialValue = emptyList()),
            flow2 = deviceLocationUseCases.observeDeviceLocations().toStateFlow(initialValue = emptyList()),
            flow3 = configurationFlow
        ) { timePunches, deviceLocations, configuration ->
            val userUuid = configuration.userUuid ?: return@combine null
            val workingHours = timePunches.toWorkingHours(
                userUuid = userUuid,
                from = configuration.from,
                to = configuration.to,
                maxShift = configuration.maxShiftHours?.hours,
                now = now()
            )
            val locations = deviceLocations.associateBy { it.uuid }
            workingHours.total.toText() to workingHours.shifts
                .map { it.toShiftItem(locations = locations) }
                .filter { !configuration.onlyWarnings || it.warned }
                .toPersistentList()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "workingHours") { report ->
                val [total, shifts] = report ?: return@observe
                updateState { it.copy(total = total, shifts = shifts) }
            }

        if (stateFlow.value.userUuid == null) {
            val userUuid = currentUserFlow.first { it != null }?.uuid
            updateState { if (it.userUuid == null) it.copy(userUuid = userUuid) else it }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Maps this shift to the item shown for it.
     *
     * @param locations The known device locations by their unique identifier.
     * @return The [ShiftItem] of the shift, with the coordinates of the locations recorded at its start and end when they are known.
     */
    private fun Shift.toShiftItem(locations: Map<Uuid, DeviceLocation>): ShiftItem = ShiftItem(
        uuid = start.uuid.toString(),
        start = from.toString(),
        end = to.toString().takeIf { end != null },
        duration = duration.toText(),
        startLocation = start.deviceLocationUuid?.let { locations[it] }?.toText(),
        endLocation = end?.deviceLocationUuid?.let { locations[it] }?.toText(),
        warning = tooLong,
        startWarning = start.warning?.translationKey,
        endWarning = end?.warning?.translationKey
    )

    /**
     * Returns this duration as whole hours and minutes, such as `7h 30m`.
     *
     * @return The duration as text.
     */
    private fun Duration.toText(): String = "${inWholeHours}h ${inWholeMinutes % 60}m"

    /**
     * Returns the coordinates of this device location, as its latitude and longitude.
     *
     * @return The coordinates as text.
     */
    private fun DeviceLocation.toText(): String = "$latitude, $longitude"

    companion object {
        private const val TAG = "WorkingHoursReportScreenStore"
    }
}
