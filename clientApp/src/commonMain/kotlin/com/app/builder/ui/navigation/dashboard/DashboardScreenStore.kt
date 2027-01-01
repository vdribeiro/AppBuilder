package com.app.builder.ui.navigation.dashboard

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.account.Account
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.equipmentuser.EquipmentUserUseCases
import com.app.builder.domain.gateway.job.JobUseCases
import com.app.builder.domain.gateway.task.TaskUseCases
import com.app.builder.domain.gateway.timepunch.TimePunchUseCases
import com.app.builder.domain.gateway.timepunch.toWorkingHours
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.shows
import com.app.builder.domain.scheduler.Job as SchedulerJob
import com.app.builder.domain.task.Task
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.ui.feature.dashboard.DashboardSync
import com.app.builder.ui.feature.dashboard.DashboardTime
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.feature.equipment.equipmentFilterDefaults
import com.app.builder.ui.feature.task.TaskItem
import com.app.builder.ui.feature.task.taskFilterDefaults
import com.app.builder.ui.feature.timepunch.timePunchFilterDefaults
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the Dashboard Screen, following the current user's time worked, tasks to do, linked equipments and sync status.
 * Each section is followed only while its client flag is on and, for the sections of an entity, while the current account can see that entity, and is hidden while it has nothing to show.
 *
 * @param state Initial Dashboard Screen state.
 * @property router The router used to open the full screen of a section.
 * @property authenticationUseCases Use cases used to observe the current user and account.
 * @property timePunchUseCases Use cases used to observe the time punches.
 * @property taskUseCases Use cases used to observe the tasks.
 * @property equipmentUserUseCases Use cases used to observe the equipments linked to the current user.
 * @property jobUseCases Use cases used to observe the current user's jobs.
 */
class DashboardScreenStore(
    state: DashboardScreenState,
    private val router: Router,
    private val authenticationUseCases: AuthenticationUseCases,
    private val timePunchUseCases: TimePunchUseCases,
    private val taskUseCases: TaskUseCases,
    private val equipmentUserUseCases: EquipmentUserUseCases,
    private val jobUseCases: JobUseCases,
): Store<DashboardScreenState, DashboardScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: DashboardScreenState, action: DashboardScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            DashboardScreenAction.OpenTimePunches -> openMine(actionBarFile = AppFile.timePunchPreferences, defaults = timePunchFilterDefaults, screen = Screen.TimePunchList)
            DashboardScreenAction.OpenTasks -> openMine(actionBarFile = AppFile.taskPreferences, defaults = taskFilterDefaults, screen = Screen.TaskList)
            DashboardScreenAction.OpenEquipments -> openMine(actionBarFile = AppFile.equipmentPreferences, defaults = equipmentFilterDefaults, screen = Screen.EquipmentList)
            DashboardScreenAction.OpenJobs -> router.navigate(screen = Screen.Jobs)
        }
    }

    /**
     * Follows each section while it is shown.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val userUuidFlow = authenticationUseCases.observeCurrentUser().map { it?.uuid }.toStateFlow(initialValue = null)
        val accountFlow = authenticationUseCases.observeCurrentAccount().toStateFlow(initialValue = null)

        shownFor(userUuidFlow = userUuidFlow, accountFlow = accountFlow) { flags, account -> flags.timePunches && account.permissions.shows(permissionType = PermissionType.TIME_PUNCH) }
            .flatMapLatest { userUuid ->
                userUuid ?: return@flatMapLatest flowOf(value = null)
                timePunchUseCases.observeTimePunches().map { timePunches ->
                    timePunches.toDashboardTime(userUuid = userUuid, now = now())
                        .takeIf { it.clockedInSince != null || it.week > Duration.ZERO }
                }
            }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "time") { time -> updateState { it.copy(time = time) } }

        shownFor(userUuidFlow = userUuidFlow, accountFlow = accountFlow) { flags, account -> flags.tasks && account.permissions.shows(permissionType = PermissionType.TASK) }
            .flatMapLatest { userUuid ->
                userUuid ?: return@flatMapLatest flowOf(value = null)
                taskUseCases.observeTasks().map { tasks ->
                    tasks.filter { it.userUuid == userUuid && it.state == Task.State.TODO && it.deletedAt == null }
                        .sortedBy { it.createdAt }
                        .map { TaskItem(task = it) }
                        .toImmutableList()
                        .takeIf { it.isNotEmpty() }
                }
            }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "tasks") { tasks -> updateState { it.copy(tasks = tasks) } }

        shownFor(userUuidFlow = userUuidFlow, accountFlow = accountFlow) { flags, account -> flags.equipments && flags.equipmentUsers && account.permissions.shows(permissionType = PermissionType.EQUIPMENT) }
            .flatMapLatest { userUuid ->
                userUuid ?: return@flatMapLatest flowOf(value = null)
                equipmentUserUseCases.observeEquipmentsOfUser(userUuid = userUuid).map { equipments ->
                    equipments.sortedBy { it.name }.map { EquipmentItem(equipment = it) }.toImmutableList().takeIf { it.isNotEmpty() }
                }
            }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "equipments") { equipments -> updateState { it.copy(equipments = equipments) } }

        shownFor(userUuidFlow = userUuidFlow, accountFlow = accountFlow) { flags, _ -> flags.jobs }
            .flatMapLatest { userUuid ->
                userUuid ?: return@flatMapLatest flowOf(value = null)
                jobUseCases.observeJobs().map { jobs ->
                    val failed = jobs.count { it.state == SchedulerJob.State.FAILED }
                    DashboardSync(waiting = jobs.size - failed, failed = failed).takeIf { jobs.isNotEmpty() }
                }
            }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "sync") { sync -> updateState { it.copy(sync = sync) } }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Follows whether a section is shown.
     *
     * @param userUuidFlow The UUID of the current user, or `null` while there is none.
     * @param accountFlow The current account, or `null` while there is none.
     * @param shown Whether the section is shown for the client flags and the current account.
     * @return A flow emitting the UUID of the current user while the section is shown, and `null` otherwise.
     */
    private fun shownFor(
        userUuidFlow: Flow<Uuid?>,
        accountFlow: Flow<Account?>,
        shown: (ClientFlags, Account) -> Boolean,
    ): Flow<Uuid?> = combine(
        flow = userUuidFlow,
        flow2 = accountFlow,
        flow3 = ClientFlags.flow,
    ) { userUuid, account, flags ->
        userUuid?.takeIf { account != null && shown(flags, account) }
    }.distinctUntilChanged()

    /**
     * Turns on the toggle for the items of the current user in the list's filters, then opens the list.
     *
     * @param actionBarFile The file the list's filters are persisted to.
     * @param defaults The list's filters used when [actionBarFile] holds nothing yet.
     * @param screen The list screen.
     * @return The [Job] representing this execution.
     */
    private fun openMine(actionBarFile: ActionBarFile, defaults: ActionBarFile.Data, screen: Screen): Job = launch(id = "openMine") {
        actionBarFile.save { (it ?: defaults).copy(showMine = true) }
        router.navigate(screen = screen)
    }

    /**
     * Computes the time worked by the user over the last day and the last week from these time punches, with the working hours of the time punch report.
     *
     * @param userUuid The UUID of the user.
     * @param now The current time, where both ranges end.
     * @return The [DashboardTime] of the user.
     */
    private fun List<TimePunch>.toDashboardTime(userUuid: Uuid, now: Instant): DashboardTime {
        val day = toWorkingHours(userUuid = userUuid, from = now - 1.days, to = now, maxShift = null, now = now)
        val week = toWorkingHours(userUuid = userUuid, from = now - 7.days, to = now, maxShift = null, now = now)
        return DashboardTime(
            clockedInSince = week.shifts.lastOrNull()?.takeIf { it.end == null }?.start?.time,
            day = day.total,
            week = week.total,
        )
    }

    companion object {
        private const val TAG = "DashboardScreenStore"
    }
}
