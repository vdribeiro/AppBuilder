package com.app.builder.ui.showcase.feature.task

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.task.Task
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.task.TaskCard
import com.app.builder.ui.feature.task.TaskItem
import com.app.builder.ui.feature.task.TaskList
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the task list, the task list as a picker, and the task card read-only and editable. */
@Composable
fun TaskShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "List") { TaskListPreview() }
        ShowcaseSection(title = "Picker list") { TaskPickerListPreview() }
        ShowcaseSection(title = "Card") { TaskCardPreview() }
        ShowcaseSection(title = "Editable card") { TaskEditableCardPreview() }
    }
}

/** Four sample tasks: one to do, one complete, one to do whose user is unknown and one deleted. */
@Composable
private fun rememberTaskItems(): ImmutableList<TaskItem> = remember {
    persistentListOf(
        TaskItem(task = Task(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), title = "Inspect the boiler", description = "Basement, room 2"), userName = "Vitor Ribeiro"),
        TaskItem(task = Task(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-10T14:30:00Z"), title = "Replace the filter", description = "Air handling unit", state = Task.State.COMPLETE), userName = "Jane Doe"),
        TaskItem(task = Task(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-11T08:15:00Z"), title = "Paint the hallway", description = "Second floor")),
        TaskItem(task = Task(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), deletedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), title = "Order cement", description = "Cancelled")),
    )
}

/** The task list with every property shown, the second task selected and a click selecting the clicked task. */
@Composable
private fun TaskListPreview() {
    val items = rememberTaskItems()
    var selectedUuid by remember { mutableStateOf(value = items[1].task.uuid.toString()) }
    TaskList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        selectedUuid = selectedUuid,
        onClick = { selectedUuid = it.task.uuid.toString() }
    )
}

/** The task list as a picker with the first task ticked and a click ticking or unticking the clicked task. */
@Composable
private fun TaskPickerListPreview() {
    val items = rememberTaskItems()
    var checkedUuids: PersistentSet<Uuid> by remember { mutableStateOf(value = persistentSetOf(items[0].task.uuid)) }
    TaskList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        checkedUuids = checkedUuids,
        onClick = { item ->
            val uuid = item.task.uuid
            checkedUuids = if (uuid in checkedUuids) checkedUuids.removing(element = uuid) else checkedUuids.adding(element = uuid)
        }
    )
}

/** The task card showing a task read-only. */
@Composable
private fun TaskCardPreview() {
    val item = remember {
        TaskItem(task = Task(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), title = "Inspect the boiler", description = "Basement, room 2"), userName = "Vitor Ribeiro")
    }
    val states = remember { Task.State.entries.toImmutableList() }
    TaskCard(
        item = item,
        enabled = false,
        states = states
    )
}

/** The task card in edit mode, with typed text, the chosen state and the user chip changing the shown task. */
@Composable
private fun TaskEditableCardPreview() {
    var item by remember {
        mutableStateOf(value = TaskItem(task = Task(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), title = "Replace the filter", description = "Air handling unit", state = Task.State.COMPLETE)))
    }
    val states = remember { Task.State.entries.toImmutableList() }
    TaskCard(
        item = item,
        enabled = true,
        states = states,
        onTitleChange = { item = item.copy(task = item.task.copy(title = it)) },
        onDescriptionChange = { item = item.copy(task = item.task.copy(description = it)) },
        onUserClick = { item = item.copy(userName = if (item.userName == "Vitor Ribeiro") null else "Vitor Ribeiro") },
        onStateChange = { item = item.copy(task = item.task.copy(state = it)) }
    )
}

/** Previews the task showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun TaskShowcasePreview() = Preview {
    TaskShowcase()
}
