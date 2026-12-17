package com.app.builder.ui.feature.task

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.domain.task.Task
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.ChoiceField
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.getDateTime

/**
 * A task card, showing every property of the task, or none while [item] is `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param item The task to show, or `null` while it's still loading.
 * @param enabled Whether the task's properties can be edited.
 * @param states Every state the task can be in, in selection order.
 * @param onTitleChange Callback for when the title changes.
 * @param onDescriptionChange Callback for when the description changes.
 * @param onStateChange Callback for when a state is selected.
 */
@Composable
fun TaskCard(
    modifier: Modifier = Modifier,
    item: TaskItem? = null,
    enabled: Boolean = false,
    states: ImmutableList<Task.State> = persistentListOf(),
    onTitleChange: (String) -> Unit = {},
    onDescriptionChange: (String) -> Unit = {},
    onStateChange: (Task.State) -> Unit = {},
) {
    val task = item?.task
    val stateKeys = remember(states) { states.map { it.translationKey }.toImmutableList() }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(all = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            if (task != null) {
                TextField(
                    label = "task_title",
                    value = task.title,
                    editing = enabled,
                    onValueChange = onTitleChange
                )
                TextField(
                    label = "task_description",
                    value = task.description,
                    editing = enabled,
                    onValueChange = onDescriptionChange,
                    maxLines = Int.MAX_VALUE
                )
                ChoiceField(
                    modifier = Modifier.testTag(tag = "task_state"),
                    label = "task_state",
                    selected = task.state.translationKey,
                    options = stateKeys,
                    editing = enabled,
                    onSelect = { key -> states.firstOrNull { it.translationKey == key }?.let(onStateChange) }
                )
            }
            MetadataSection(
                entries = persistentListOf(
                    "task_uuid" to task?.uuid?.toString(),
                    "task_modified_at" to task?.modifiedAt?.let { getDateTime(utc = it.toString()) },
                    "task_deleted_at" to task?.deletedAt?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun TaskCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "task_title" to "Title",
            "task_description" to "Description",
            "task_state" to "State",
            "task_state_todo" to "To do",
            "task_state_complete" to "Complete",
            "task_modified_at" to "Modified At",
        )
    )
    val states = Task.State.entries.toImmutableList()
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        TaskCard(
            item = TaskItem(task = Task(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), title = "Task", description = "Noice!")),
            enabled = false,
            states = states
        )
        TaskCard(
            item = TaskItem(task = Task(title = "Task", description = "Noice!", state = Task.State.COMPLETE)),
            enabled = true,
            states = states
        )
    }
}

@PreviewLightDark
@Composable
private fun TaskCardLoadingPreview() = Preview {
    TaskCard()
}
