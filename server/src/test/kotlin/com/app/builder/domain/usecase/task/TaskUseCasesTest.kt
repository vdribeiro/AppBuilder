package com.app.builder.domain.usecase.task

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.update
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.TaskTable
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class TaskUseCasesTest: TestCase() {

    /** Verifies that upserting a task makes it retrievable. */
    @Test
    fun crudTasks() = runServerTest {
        val taskUseCases = dependency.get()
            .useCases
            .taskUseCases
        val lastSyncUtc = now() - 1.days

        assertTrue(actual = taskUseCases.getTasks(userUuid = null, lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())
        assertEquals(expected = Outcome.Success(data = Unit), actual = taskUseCases.upsertTask(task = FakeData.task))
        assertEquals(expected = listOf(element = FakeData.task), actual = taskUseCases.getTasks(userUuid = null, lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped())
    }

    /** Verifies that fetching the tasks of a user returns only the tasks assigned to it, leaving out the ones of another user. */
    @Test
    fun getTasksOfUser() = runServerTest {
        val taskUseCases = dependency.get()
            .useCases
            .taskUseCases
        val ownTask = FakeData.task.copy(uuid = uuid(), userUuid = FakeData.user.uuid)
        val otherTask = FakeData.task.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)
        listOf(ownTask, otherTask).forEach { assertEquals(expected = Outcome.Success(data = Unit), actual = taskUseCases.upsertTask(task = it)) }

        val tasks = taskUseCases.getTasks(userUuid = FakeData.user.uuid, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped()
        assertEquals(expected = listOf(element = ownTask), actual = tasks)
        assertEquals(expected = ownTask, actual = taskUseCases.getTask(uuid = ownTask.uuid).successData().unstamped())
    }

    /** Verifies that fetching a single task returns it, and null for an unknown UUID. */
    @Test
    fun getTask() = runServerTest {
        val taskUseCases = dependency.get()
            .useCases
            .taskUseCases

        assertEquals(expected = Outcome.Success(data = Unit), actual = taskUseCases.upsertTask(task = FakeData.task))
        assertEquals(expected = FakeData.task, actual = taskUseCases.getTask(uuid = FakeData.task.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = taskUseCases.getTask(uuid = uuid()))
    }

    /** Verifies that when the database fails, its reads and writes report [Outcome.Error] rather than an empty list, a missing task or a refused write. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val taskUseCases = dependency.get()
            .useCases
            .taskUseCases
        database.get().reset()

        listOf(
            "getTasks" to taskUseCases.getTasks(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize),
            "getTask" to taskUseCases.getTask(uuid = FakeData.task.uuid),
            "upsertTask" to taskUseCases.upsertTask(task = FakeData.task)
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }

    /** Verifies that a stored task with an unknown state is left out of the task list and reported as not found. */
    @Test
    fun unknownStoredStateIsSkipped() = runServerTest {
        val taskUseCases = dependency.get()
            .useCases
            .taskUseCases
        assertEquals(expected = Outcome.Success(data = Unit), actual = taskUseCases.upsertTask(task = FakeData.task))

        database.get().safeTransaction {
            TaskTable.update(where = { TaskTable.uuid eq FakeData.task.uuid }) { it[TaskTable.state] = "UNKNOWN" }
        }.getOrThrow()

        assertEquals(expected = Outcome.NotFound, actual = taskUseCases.getTask(uuid = FakeData.task.uuid))
        assertTrue(actual = taskUseCases.getTasks(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())
    }
}
