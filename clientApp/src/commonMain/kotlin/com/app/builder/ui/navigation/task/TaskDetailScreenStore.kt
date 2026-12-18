package com.app.builder.ui.navigation.task

import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.task.TaskUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.task.Task
import com.app.builder.ui.feature.task.TaskItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the Task Detail Screen, observing the task and the usernames while viewing it, and applying, saving and discarding edits while editing it.
 *
 * @param state Initial Task Detail Screen state.
 * @property router The router used for navigation.
 * @property taskUseCases Use cases used to observe and save the task.
 * @property userUseCases Use cases used to observe the users the task can be assigned to.
 * @property authenticationUseCases Use cases used to observe the current user and what its account can do with tasks.
 * @property taskUuid UUID of the task being displayed.
 * @property new Whether the task is new and not stored yet, starting it in edit mode.
 */
class TaskDetailScreenStore(
    state: TaskDetailScreenState,
    private val router: Router,
    private val taskUseCases: TaskUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val taskUuid: String,
    private val new: Boolean = false
): Store<TaskDetailScreenState, TaskDetailScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Starts a [new] task in edit mode, assigned to the current user.
     * Then observes the usernames, whether the user of the task can be changed and the task with [taskUuid], ignoring its changes while it's being edited.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = taskUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid task uuid")
            return@launch
        }

        val currentUserFlow = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        combine(
            flow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList()),
            flow2 = currentUserFlow
        ) { users, currentUser ->
            (users + listOfNotNull(currentUser)).associate { it.uuid to it.name }.toImmutableMap()
        }.observe(id = "userNames") { userNames ->
            updateState { it.copy(userNames = userNames).refreshed() }
        }

        authenticationUseCases.observeCurrentAccount().observe(id = "currentAccount") { account ->
            val userPickable = account?.hasPermission(permissionType = PermissionType.TASK, action = if (new) PermissionAction.CREATE else PermissionAction.EDIT) ?: false
            updateState { it.copy(userPickable = userPickable) }
        }

        if (new) {
            val userUuid = currentUserFlow.first { it != null }?.uuid ?: return@launch
            updateState { it.copy(editing = true, new = true).withTask(task = Task(uuid = uuid, userUuid = userUuid)) }
        }

        taskUseCases.observeTask(uuid = uuid).observe(id = "task") { task ->
            updateState { if (it.editing) it else it.withTask(task = task) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: TaskDetailScreenState, action: TaskDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is TaskDetailScreenAction.ChangeTitle -> updateState { it.edited { task -> task.copy(title = action.title) } }
            is TaskDetailScreenAction.ChangeDescription -> updateState { it.edited { task -> task.copy(description = action.description) } }
            is TaskDetailScreenAction.ChangeState -> updateState { it.edited { task -> task.copy(state = action.state) } }
            is TaskDetailScreenAction.ChangeUser -> if (state.userPickable) updateState { it.edited { task -> task.copy(userUuid = action.userUuid) } }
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
        updateState { it.copy(editing = false, new = false).withTask(task = task) }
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
        updateState { it.copy(editing = false).withTask(task = task) }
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
        updateState { it.withTask(task = task) }
    }

    /**
     * Applies an edit to the task of this state.
     *
     * @param edit Returns the edited task.
     * @return This state with the edited task, or unchanged when it has no task.
     */
    private fun TaskDetailScreenState.edited(edit: (Task) -> Task): TaskDetailScreenState = item?.let { withTask(task = edit(it.task)) } ?: this

    /**
     * Builds the item of this state again, with the user name of its current task.
     *
     * @return This state with its item built again.
     */
    private fun TaskDetailScreenState.refreshed(): TaskDetailScreenState = withTask(task = item?.task)

    /**
     * Sets the task of this state, naming its user from [TaskDetailScreenState.userNames].
     *
     * @param task The task, or `null` for none.
     * @return This state with the item of the task.
     */
    private fun TaskDetailScreenState.withTask(task: Task?): TaskDetailScreenState = copy(
        item = task?.let { TaskItem(task = it, userName = userNames[it.userUuid]) }
    )

    companion object {
        private const val TAG = "TaskDetailScreenStore"
    }
}
