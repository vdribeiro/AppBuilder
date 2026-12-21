package com.app.builder.ui.navigation.task

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.domain.task.Task
import com.app.builder.ui.feature.task.TaskItem

/** Actions that can be dispatched to a task list store. */
sealed interface TaskListScreenAction {
    /**
     * Selects a task, either navigating to its detail screen or toggling its selection when in delete mode.
     *
     * @param taskUuid UUID of the task that was selected.
     */
    data class SelectTask(val taskUuid: String): TaskListScreenAction

    /** Requests a tasks sync. */
    data object SyncTasks: TaskListScreenAction
}

/**
 * State of the task list, holding the tasks to display and whether batch delete selection is active.
 *
 * @property tasks Tasks currently displayed.
 * @property visibleProperties Task properties shown on each row.
 * @property openTaskUuid UUID of the task whose detail screen is open, or `null` when none is.
 * @property selectedTaskUuid UUID of the task selected last, kept after its detail screen closes, or `null` when none was selected.
 */
data class TaskListScreenState(
    val tasks: ImmutableList<TaskItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<Task.Property> = persistentSetOf(),
    val openTaskUuid: String? = null,
    val selectedTaskUuid: String? = null,
)
