package com.app.builder.ui.navigation.task

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.domain.task.Task
import com.app.builder.ui.feature.task.TaskItem

/** Actions supported by the Task Detail Screen. */
sealed interface TaskDetailScreenAction {
    /**
     * Updates the task's title.
     *
     * @param title The new title value.
     */
    data class ChangeTitle(val title: String): TaskDetailScreenAction
    /**
     * Updates the task's description.
     *
     * @param description The new description value.
     */
    data class ChangeDescription(val description: String): TaskDetailScreenAction
    /**
     * Updates the task's state.
     *
     * @param state The new state value.
     */
    data class ChangeState(val state: Task.State): TaskDetailScreenAction
    /**
     * Updates the user the task is assigned to.
     *
     * @param userUuid The unique identifier of the new user.
     */
    data class ChangeUser(val userUuid: Uuid): TaskDetailScreenAction
    /** Start editing the current task. */
    data object Edit: TaskDetailScreenAction
    /** Save the edited task and stop editing it. */
    data object Save: TaskDetailScreenAction
    /** Discard the edits, then reload the stored task and stop editing it, or leave the screen when the task is new. */
    data object Cancel: TaskDetailScreenAction
    /** Delete the current task. */
    data object Delete: TaskDetailScreenAction
    /** Restore the current deleted task. */
    data object Restore: TaskDetailScreenAction
}

/**
 * State of the Task Detail Screen.
 *
 * @property item Task being viewed or edited, or `null` while it's still loading.
 * @property editing Whether the task is being edited, which stops it from following the stored task.
 * @property new Whether the task is new and not stored yet.
 * @property userPickable Whether the current user can change the user of the task to another user. A new task needs the create action granted for every user's tasks, and a stored one needs the edit action granted for every user's tasks.
 * @property states Every task state, in selection order.
 * @property userNames Names of the known users by their unique identifier.
 */
data class TaskDetailScreenState(
    val item: TaskItem? = null,
    val editing: Boolean = false,
    val new: Boolean = false,
    val userPickable: Boolean = false,
    val states: ImmutableList<Task.State> = Task.State.entries.toPersistentList(),
    val userNames: ImmutableMap<Uuid, String> = persistentMapOf(),
)
