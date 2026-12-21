package com.app.builder.ui.navigation.dashboard

import kotlinx.collections.immutable.ImmutableList
import com.app.builder.ui.feature.dashboard.DashboardSync
import com.app.builder.ui.feature.dashboard.DashboardTime
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.feature.task.TaskItem

/** Actions supported by the Dashboard Screen. */
sealed interface DashboardScreenAction {
    /** Opens the time punch list showing only the current user's time punches. */
    data object OpenTimePunches: DashboardScreenAction
    /** Opens the task list showing only the current user's tasks. */
    data object OpenTasks: DashboardScreenAction
    /** Opens the equipment list showing only the equipments linked to the current user. */
    data object OpenEquipments: DashboardScreenAction
    /** Opens the Jobs Screen. */
    data object OpenJobs: DashboardScreenAction
}

/**
 * State of the Dashboard Screen. A value is `null` while its section is hidden: while it is turned off, can't be seen by the current account, or has nothing to show.
 *
 * @property time The time worked by the current user over the last day and the last week.
 * @property tasks The current user's tasks to do, oldest first.
 * @property equipments The equipments linked to the current user, by name.
 * @property sync The number of the current user's changes waiting to sync and failed.
 */
data class DashboardScreenState(
    val time: DashboardTime? = null,
    val tasks: ImmutableList<TaskItem>? = null,
    val equipments: ImmutableList<EquipmentItem>? = null,
    val sync: DashboardSync? = null,
)
