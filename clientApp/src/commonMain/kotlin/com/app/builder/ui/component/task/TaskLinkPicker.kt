package com.app.builder.ui.component.task

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.Task
import com.app.builder.domain.gateway.task.TaskUseCases
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPicker
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.component.list.TaskItem
import com.app.builder.ui.component.list.TaskList
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Creates the store of a task picker, picking from every task that is not deleted, with the task list filters.
 *
 * @param taskUseCases Use cases used to observe every task.
 * @param single Whether at most one task is ticked.
 * @return The task picker store.
 */
internal fun taskLinkPickerStore(taskUseCases: TaskUseCases, single: Boolean = false): LinkPickerStore<Task, TaskItem> = LinkPickerStore(
    state = LinkPickerState(filters = taskFilterDefaults),
    candidates = taskUseCases.observeTasks().map { tasks -> tasks.filter { it.deletedAt == null } },
    filters = flow { emitAll(flow = AppFile.TaskPreferences.cache().map { it ?: taskFilterDefaults }) },
    uuid = { it.uuid },
    single = single,
    toItems = { candidates, filters, picked ->
        candidates.filtered(actionBarData = filters.copy(showDeleted = false)).map { task ->
            task.toTaskItem(visibilityProperties = filters.visibleProperties, selectedUuid = null).copy(checked = task.uuid in picked)
        }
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
    store: Store<LinkPickerState<Task, TaskItem>, LinkPickerAction>,
    filtersStore: Store<FiltersState, FiltersAction>,
    title: String = "",
    onConfirm: (ImmutableList<Link>) -> Unit = {},
) {
    LinkPicker(
        modifier = Modifier.testTag(tag = "task_picker"),
        store = store,
        filtersStore = filtersStore,
        title = title,
        onConfirm = { tasks -> onConfirm(tasks.map { Link(uuid = it.uuid, name = it.title) }.toImmutableList()) },
    ) { items, onClick ->
        TaskList(items = items, onClick = { onClick(it.uuid) })
    }
}

@PreviewLightDark
@Composable
private fun TaskLinkPickerPreview() = Preview {
    InjectTranslations(translations = mapOf("nfc_pick_entity" to "Pick an item"))
    TaskLinkPicker(
        store = previewStore(
            initialState = LinkPickerState(
                open = true,
                items = persistentListOf(TaskItem(title = "Inspect the boiler", checked = true), TaskItem(title = "Replace the filter", checked = false)),
            )
        ),
        filtersStore = previewStore(initialState = FiltersState()),
        title = "nfc_pick_entity",
    )
}
