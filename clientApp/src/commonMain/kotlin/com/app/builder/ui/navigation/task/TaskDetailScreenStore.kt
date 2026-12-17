package com.app.builder.ui.navigation.task

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.gateway.task.TaskUseCases
import com.app.builder.domain.task.Task
import com.app.builder.ui.feature.task.TaskItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the Task Detail Screen, observing the task while viewing it, and applying, saving and discarding edits while editing it.
 *
 * @param state Initial Task Detail Screen state.
 * @property router The router used for navigation.
 * @property taskUseCases Use cases used to observe and save the task.
 * @property taskUuid UUID of the task being displayed.
 * @property new Whether the task is new and not stored yet, starting it in edit mode.
 */
class TaskDetailScreenStore(
    state: TaskDetailScreenState,
    private val router: Router,
    private val taskUseCases: TaskUseCases,
    private val taskUuid: String,
    private val new: Boolean = false
): Store<TaskDetailScreenState, TaskDetailScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Starts a [new] task in edit mode, then observes the task with [taskUuid], ignoring its changes while it's being edited.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = taskUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid task uuid")
            return@launch
        }

        if (new) updateState { it.copy(item = TaskItem(task = Task(uuid = uuid)), editing = true, new = true) }

        taskUseCases.observeTask(uuid = uuid).observe(id = "task") { task ->
            updateState { if (it.editing) it else it.copy(item = task?.let { stored -> TaskItem(task = stored) }) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: TaskDetailScreenState, action: TaskDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is TaskDetailScreenAction.ChangeTitle -> updateState { it.edited { task -> task.copy(title = action.title) } }
            is TaskDetailScreenAction.ChangeDescription -> updateState { it.edited { task -> task.copy(description = action.description) } }
            is TaskDetailScreenAction.ChangeState -> updateState { it.edited { task -> task.copy(state = action.state) } }
            TaskDetailScreenAction.Edit -> updateState { it.copy(editing = true) }
            TaskDetailScreenAction.Save -> save(state = state)
            TaskDetailScreenAction.Cancel -> cancel(state = state)
            TaskDetailScreenAction.Delete -> delete(state = state)
            TaskDetailScreenAction.Restore -> restore(state = state)
        }
    }

    /**
     * Saves the edited task and stops editing it.
     *
     * @param state Task Detail Screen state at the time the save was requested.
     * @return The [Job] representing this execution.
     */
    private fun save(state: TaskDetailScreenState): Job = launch(id = "save") {
        val task = state.item?.task?.copy(modifiedAt = now()) ?: return@launch
        taskUseCases.upsertTask(task = task)
        updateState { it.copy(item = TaskItem(task = task), editing = false, new = false) }
    }

    /**
     * Discards the edits, then reloads the stored task and stops editing it, or leaves the screen when the task is new.
     *
     * @param state Task Detail Screen state at the time the cancel was requested.
     * @return The [Job] representing this execution.
     */
    private fun cancel(state: TaskDetailScreenState): Job = launch(id = "cancel") {
        if (state.new) {
            router.back()
            return@launch
        }
        val task = state.item?.let { taskUseCases.observeTask(uuid = it.task.uuid).firstOrNull() }
        updateState { it.copy(item = task?.let { stored -> TaskItem(task = stored) }, editing = false) }
    }

    /**
     * Soft deletes the task by setting its deletion and modification times, then leaves the screen.
     *
     * @param state Task Detail Screen state at the time the delete was requested.
     * @return The [Job] representing this execution.
     */
    private fun delete(state: TaskDetailScreenState): Job = launch(id = "delete") {
        val now = now()
        val task = state.item?.task?.copy(deletedAt = now, modifiedAt = now)
        task?.let { taskUseCases.upsertTask(task = it) }
        router.back()
    }

    /**
     * Clears the deletion of the task, so it is active again, and keeps viewing it.
     *
     * @param state Task Detail Screen state at the time the restore was requested.
     * @return The [Job] representing this execution.
     */
    private fun restore(state: TaskDetailScreenState): Job = launch(id = "restore") {
        val task = state.item?.task?.copy(deletedAt = null, modifiedAt = now()) ?: return@launch
        taskUseCases.upsertTask(task = task)
        updateState { it.copy(item = TaskItem(task = task)) }
    }

    /**
     * Applies an edit to the task of this state.
     *
     * @param edit Returns the edited task.
     * @return This state with the edited task, or unchanged when it has no task.
     */
    private fun TaskDetailScreenState.edited(edit: (Task) -> Task): TaskDetailScreenState = copy(item = item?.let { it.copy(task = edit(it.task)) })

    companion object {
        private const val TAG = "TaskDetailScreenStore"
    }
}
