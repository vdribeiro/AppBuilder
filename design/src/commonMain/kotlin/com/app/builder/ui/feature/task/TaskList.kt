package com.app.builder.ui.feature.task

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.core.security.uuid
import com.app.builder.domain.task.Task
import com.app.builder.domain.task.Task.Property
import com.app.builder.ui.Preview
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.component.list.ScrollToItem
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime

/**
 * Task list, showing on each row only the properties in [visibleProperties].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [TaskItem]s.
 * @param visibleProperties The task properties shown on each row.
 * @param selectedUuid UUID of the task that is currently open, shown as selected, or `null` for none.
 * @param checkedUuids UUIDs of the tasks ticked in a picker, or `null` outside a picker, where rows have no checkbox.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun TaskList(
    modifier: Modifier = Modifier,
    items: ImmutableList<TaskItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    selectedUuid: String? = null,
    checkedUuids: ImmutableSet<Uuid>? = null,
    scrollToUuid: String? = null,
    onClick: (TaskItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.task.uuid.toString() }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "task_list")
            .fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.task.uuid.toString() }) { index, item ->
            val task = item.task
            val uuid = task.uuid.toString()
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "task_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                deleted = task.deletedAt != null,
                checked = checkedUuids?.contains(element = task.uuid),
                headline = task.title.takeIf { Property.TITLE in visibleProperties },
                supporting = task.description.takeIf { Property.DESCRIPTION in visibleProperties },
                metadata = listOf(
                    item.userName?.takeIf { Property.USER_NAME in visibleProperties },
                    uuid.takeIf { Property.UUID in visibleProperties },
                    task.userUuid.takeIf { Property.USER_UUID in visibleProperties }?.toString(),
                    task.createdAt.takeIf { Property.CREATED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    task.modifiedAt.takeIf { Property.MODIFIED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    task.deletedAt?.takeIf { Property.DELETED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                ),
                leadingContent = if (Property.STATE in visibleProperties) {
                    { Icon(imageVector = if (task.state == Task.State.COMPLETE) Icons.Default.CheckCircle else Icons.Outlined.RadioButtonUnchecked) }
                } else null
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun TaskListPreview() = Preview {
    val selected = Task(userUuid = uuid(), title = "More things", description = "Shiny", state = Task.State.COMPLETE)
    TaskList(
        items = persistentListOf(
            TaskItem(task = Task(userUuid = uuid(), title = "Things")),
            TaskItem(task = selected, userName = "Vitor Ribeiro"),
            TaskItem(task = Task(userUuid = uuid(), title = "Gone", deletedAt = Instant.parse(input = "2026-11-09T10:00:00Z")))
        ),
        visibleProperties = persistentSetOf(Property.TITLE, Property.DESCRIPTION, Property.STATE, Property.USER_NAME),
        selectedUuid = selected.uuid.toString()
    )
}

@PreviewLightDark
@Composable
private fun TaskListPickerPreview() = Preview {
    val checked = Task(userUuid = uuid(), title = "Inspect the boiler")
    TaskList(
        items = persistentListOf(
            TaskItem(task = checked),
            TaskItem(task = Task(userUuid = uuid(), title = "Replace the filter"))
        ),
        visibleProperties = persistentSetOf(Property.TITLE),
        checkedUuids = persistentSetOf(checked.uuid)
    )
}
