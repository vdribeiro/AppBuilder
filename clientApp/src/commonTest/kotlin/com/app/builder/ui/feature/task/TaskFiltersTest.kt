package com.app.builder.ui.feature.task

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.task.Task
import com.app.builder.domain.task.Task.Property
import com.app.builder.test.TestCase

class TaskFiltersTest: TestCase() {

    /** A deleted task whose properties all differ from [second]. */
    private val first = TaskItem(
        task = Task(
            uuid = uuid(),
            modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
            deletedAt = Instant.parse(input = "2020-01-02T00:00:00Z"),
            title = "Alpha",
            description = "First description",
            state = Task.State.TODO,
            userUuid = uuid(),
        ),
        userName = "Anna",
    )

    /** A deleted task whose properties all differ from [first]. */
    private val second = TaskItem(
        task = Task(
            uuid = uuid(),
            modifiedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
            deletedAt = Instant.parse(input = "2021-01-02T00:00:00Z"),
            title = "Beta",
            description = "Second description",
            state = Task.State.COMPLETE,
            userUuid = uuid(),
        ),
        userName = "Bruno",
    )

    /** Verifies that sorting by each sortable property in descending order gives the reverse of sorting by it in ascending order. */
    @Test
    fun sortsByEverySortableProperty() = runUnitTest {
        (Property.entries - Property.STATE).forEach { property ->
            val ascending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = true, showDeleted = true))
            val descending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = false, showDeleted = true))

            assertEquals(expected = ascending.reversed(), actual = descending, message = property.name)
        }
    }

    /** Verifies that sorting by the state, which is not sortable, keeps the tasks in their order. */
    @Test
    fun stateSortKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = Property.STATE.name, showDeleted = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }

    /** Verifies that an unknown sort property keeps the tasks in their order. */
    @Test
    fun unknownSortPropertyKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = "UNKNOWN", showDeleted = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }

    /** Verifies that a search matching no property of any task, including an unknown property, keeps none of them. */
    @Test
    fun searchMatchingNoPropertyKeepsNothing() = runUnitTest {
        val searchableProperties = Property.entries.map { it.name } + "UNKNOWN"

        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "no match", searchableProperties = searchableProperties, showDeleted = true))

        assertEquals(expected = emptyList(), actual = filtered)
    }

    /** Verifies that a search keeps the tasks whose searched property contains it, ignoring case. */
    @Test
    fun searchKeepsTheMatchingTasks() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "SECOND", searchableProperties = listOf(Property.DESCRIPTION.name), showDeleted = true))

        assertEquals(expected = listOf(second), actual = filtered)
    }

    /** Verifies that showing only the items of the current user keeps the tasks of that user, and that every task is kept otherwise. */
    @Test
    fun showMineKeepsTheCurrentUsers() = runUnitTest {
        val mine = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showMine = true, showDeleted = true), userUuid = first.task.userUuid)
        val all = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showDeleted = true), userUuid = first.task.userUuid)

        assertEquals(expected = listOf(element = first), actual = mine)
        assertEquals(expected = setOf(first, second), actual = all.toSet())
    }
}
