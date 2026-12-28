package com.app.builder.ui.navigation.task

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
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.task.TaskUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.feature.task.filtered
import com.app.builder.ui.feature.task.named
import com.app.builder.ui.feature.task.toTaskProperties
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the task list, combining tasks with their users and the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial task list state.
 * @property router The router used for navigation.
 * @property taskUseCases Use cases used to observe and delete tasks.
 * @property userUseCases Use cases used to observe the users the tasks are assigned to.
 * @property authenticationUseCases Use cases used to observe the current user.
 */
class TaskListScreenStore(
    state: TaskListScreenState,
    private val router: Router,
    private val taskUseCases: TaskUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases
): Store<TaskListScreenState, TaskListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: TaskListScreenState, action: TaskListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is TaskListScreenAction.SelectTask -> selectTask(action = action)
            TaskListScreenAction.SyncTasks -> syncTasks()
        }
    }

    /**
     * Observes tasks with the names of their users and keeps the displayed list in sync.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val tasksFlow = taskUseCases.observeTasks().toStateFlow(initialValue = emptyList())
        val usersFlow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList())
        val currentUserFlow = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        val actionBarDataFlow = AppFile.taskPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow { (router.backStack.lastOrNull { it is Screen.TaskDetail } as? Screen.TaskDetail)?.uuid }
            .distinctUntilChanged()
        launch(id = "selectedTask") {
            selectedUuidFlow.collect { uuid -> updateState { it.copy(openTaskUuid = uuid, selectedTaskUuid = uuid ?: it.selectedTaskUuid) } }
        }

        val namedTasksFlow = combine(
            flow = tasksFlow,
            flow2 = usersFlow,
            flow3 = currentUserFlow
        ) { tasks, users, currentUser ->
            tasks.named(users = users, currentUser = currentUser)
        }

        combine(
            flow = namedTasksFlow,
            flow2 = actionBarDataFlow,
            flow3 = currentUserFlow,
        ) { tasks, actionBarData, currentUser ->
            Triple(first = tasks, second = actionBarData, third = currentUser)
        }.mapLatest { [tasks, actionBarData, currentUser] ->
            tasks.filtered(actionBarData = actionBarData, userUuid = currentUser?.uuid).toPersistentList() to actionBarData.visibleProperties.toTaskProperties()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterTasks") { [tasks, visibleProperties] ->
                updateState { it.copy(tasks = tasks, visibleProperties = visibleProperties) }
                AppFile.taskPreferences.saveCount(count = tasks.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Navigates to the detail screen of the selected task.
     *
     * @param action Action carrying the UUID of the selected task.
     * @return The [Job] representing this execution.
     */
    private fun selectTask(action: TaskListScreenAction.SelectTask): Job = launch(id = "selectTask") {
        router.navigate(screen = Screen.TaskDetail(uuid = action.taskUuid), option = Router.NavOption.REPLACE_LAST)
    }

    /**
     * Requests a tasks sync, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun syncTasks(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "syncTasks") {
            taskUseCases.syncTasks()
        }
    }

    companion object {
        private const val TAG = "TaskListScreenStore"
    }
}