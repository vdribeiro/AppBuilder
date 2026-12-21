package com.app.builder.ui.feature.task

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.task.TaskUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.task.Task
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPicker
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Creates the store of a task picker, picking from every task that is not deleted, with the task list filters.
 *
 * @param taskUseCases Use cases used to observe every task.
 * @param userUseCases Use cases used to observe the users the tasks are assigned to.
 * @param authenticationUseCases Use cases used to observe the current user.
 * @param single Whether at most one task is ticked.
 * @return The task picker store.
 */
internal fun taskLinkPickerStore(
    taskUseCases: TaskUseCases,
    userUseCases: UserUseCases,
    authenticationUseCases: AuthenticationUseCases,
    single: Boolean = false
): LinkPickerStore<TaskItem, TaskItem> = LinkPickerStore(
    state = LinkPickerState(filters = taskFilterDefaults),
    candidates = combine(
        flow = taskUseCases.observeTasks(),
        flow2 = userUseCases.observeUsers(),
        flow3 = authenticationUseCases.observeCurrentUser()
    ) { tasks, users, currentUser ->
        tasks.filter { it.deletedAt == null }.named(users = users, currentUser = currentUser)
    },
    filters = flow { emitAll(flow = AppFile.taskPreferences.cache().map { it ?: taskFilterDefaults }) },
    uuid = { it.task.uuid },
    single = single,
    toItems = { candidates, filters, _ ->
        candidates.filtered(actionBarData = filters.copy(showMine = false, showDeleted = false))
    }
)

/**
 * A dialog to tick the tasks to link, shown while the picker is open.
 *
 * @param store Provides the task picker state and receives its actions.
 * @param filtersStore The task list filters.
 * @param title The title of the dialog, translated.
 * @param onConfirm Callback for when the dialog is saved, with the ticked tasks as links.
 */
@Composable
fun TaskLinkPicker(
    store: Store<LinkPickerState<TaskItem, TaskItem>, LinkPickerAction>,
    filtersStore: Store<FiltersState, FiltersAction>,
    title: String = "",
    onConfirm: (ImmutableList<Link>) -> Unit = {},
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val visibleProperties = remember(state.filters.visibleProperties) { state.filters.visibleProperties.toTaskProperties() }

    LinkPicker(
        modifier = Modifier.testTag(tag = "task_picker"),
        store = store,
        filtersStore = filtersStore,
        title = title,
        onConfirm = { tasks -> onConfirm(tasks.map { Link(uuid = it.task.uuid, name = it.task.title) }.toImmutableList()) },
    ) { items, onClick ->
        TaskList(items = items, visibleProperties = visibleProperties, checkedUuids = state.picked, onClick = { onClick(it.task.uuid.toString()) })
    }
}

@PreviewLightDark
@Composable
private fun TaskLinkPickerPreview() = Preview {
    InjectTranslations(translations = mapOf("nfc_pick_entity" to "Pick an item"))
    val picked = Task(userUuid = uuid(), title = "Inspect the boiler")
    TaskLinkPicker(
        store = previewStore(
            initialState = LinkPickerState(
                open = true,
                picked = persistentSetOf(picked.uuid),
                filters = taskFilterDefaults,
                items = persistentListOf(TaskItem(task = picked), TaskItem(task = Task(userUuid = uuid(), title = "Replace the filter"))),
            )
        ),
        filtersStore = previewStore(initialState = FiltersState()),
        title = "nfc_pick_entity",
    )
}
