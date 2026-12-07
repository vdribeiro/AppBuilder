package com.app.builder.ui.navigation.task

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import androidx.compose.runtime.snapshotFlow
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.task.TaskUseCases
import com.app.builder.ui.component.task.filtered
import com.app.builder.ui.component.task.toTaskItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the task list, combining tasks with the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial task list state.
 * @property router The router used for navigation.
 * @property taskUseCases Use cases used to observe and delete tasks.
 */
class TaskListScreenStore(
    state: TaskListScreenState,
    private val router: Router,
    private val taskUseCases: TaskUseCases
): Store<TaskListScreenState, TaskListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: TaskListScreenState, action: TaskListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is TaskListScreenAction.SelectTask -> selectTask(action = action)
        }
    }

    /**
     * Observes tasks and keeps the displayed list in sync.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val tasksFlow = taskUseCases.observeTasks().toStateFlow(initialValue = emptyList())
        val actionBarDataFlow = AppFile.TaskPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow { (router.backStack.lastOrNull { it is Screen.TaskDetail } as? Screen.TaskDetail)?.uuid }
            .distinctUntilChanged()
        launch(id = "selectedTask") {
            selectedUuidFlow.filterNotNull().collect { uuid -> updateState { it.copy(selectedTaskUuid = uuid) } }
        }

        val tasksActionBarFlow = combine(
            flow = tasksFlow,
            flow2 = actionBarDataFlow,
        ) { tasks, actionBarData ->
            tasks to actionBarData
        }.mapLatest { [tasks, actionBarData] ->
            tasks.filtered(actionBarData = actionBarData) to actionBarData
        }

        combine(
            flow = tasksActionBarFlow,
            flow2 = selectedUuidFlow
        ) { [tasks, actionBar], selectedUuid ->
            tasks
                .map { it.toTaskItem(visibilityProperties = actionBar.visibleProperties, selectedUuid = selectedUuid) }
                .toPersistentList()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterTasks") { tasks ->
                updateState { it.copy(tasks = tasks) }
                AppFile.TaskPreferences.saveCount(count = tasks.size)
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

    companion object {
        private const val TAG = "TaskListScreenStore"
    }
}