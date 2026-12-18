package com.app.builder.domain.gateway.task

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.task.Task
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class TaskUseCasesTest: TestCase() {

    /** Verifies that upserting a task makes it observable both individually and in the task list. */
    @Test
    fun crudTask() = runUnitTest {
        val taskUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .taskUseCases

        assertTrue(actual = taskUseCases.observeTasks().firstOrNull().orEmpty().isEmpty())
        taskUseCases.upsertTask(task = FakeData.task)
        assertEquals(expected = listOf(element = FakeData.task), actual = taskUseCases.observeTasks().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.task, actual = taskUseCases.observeTask(uuid = FakeData.task.uuid).firstOrNull())
    }

    /** Verifies that the task list includes the deleted tasks. */
    @Test
    fun filterTasks() = runUnitTest {
        val taskUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .taskUseCases
        val deletedTask = FakeData.task.copy(uuid = uuid(), deletedAt = now())

        taskUseCases.upsertTask(task = FakeData.task)
        taskUseCases.upsertTask(task = deletedTask)

        assertEquals(expected = setOf(FakeData.task, deletedTask), actual = taskUseCases.observeTasks().firstOrNull().orEmpty().toSet())
    }

    /** The permissions of an account that reads, creates and edits only the tasks assigned to its user, and deletes none. */
    private val ownTaskPermissions = mapOf(PermissionType.TASK to (PermissionType.TASK.full - PermissionAction.DELETE).mapValues { PermissionScope.MINE })

    /** Verifies that a user that creates and edits only its own tasks creates and edits a task assigned to it, but can't delete it, assign it to another user or create a task assigned to another user. */
    @Test
    fun ownScopeWritesOnlyAssignedTasks() = runUnitTest {
        val account = FakeData.account.copy(permissions = ownTaskPermissions)
        val taskUseCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
            .taskUseCases
        val ownTask = FakeData.task.copy(userUuid = account.userUuid)
        val editedTask = ownTask.copy(title = "Edited", state = Task.State.COMPLETE)

        taskUseCases.upsertTask(task = ownTask)
        taskUseCases.upsertTask(task = editedTask)
        taskUseCases.upsertTask(task = editedTask.copy(deletedAt = now()))
        taskUseCases.upsertTask(task = editedTask.copy(userUuid = FakeData.adminUser.uuid))
        taskUseCases.upsertTask(task = FakeData.task.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid))

        assertEquals(expected = listOf(element = editedTask), actual = taskUseCases.observeTasks().firstOrNull().orEmpty())
    }

    /** Verifies that a user that writes only its own tasks can't assign to itself a task assigned to another user, while a user that reads every task observes them all. */
    @Test
    fun ownScopeTakesNoTask() = runUnitTest {
        val adminUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.taskUseCases
        val adminTask = FakeData.task.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)
        val otherTask = FakeData.task.copy(userUuid = uuid())
        adminUseCases.upsertTask(task = otherTask)
        adminUseCases.upsertTask(task = adminTask)

        val account = FakeData.account.copy(permissions = ownTaskPermissions)
        val taskUseCases = dependency.get().getUserDependency(account = account).useCases.taskUseCases
        taskUseCases.upsertTask(task = otherTask.copy(userUuid = account.userUuid))
        taskUseCases.upsertTask(task = adminTask.copy(userUuid = account.userUuid))

        assertTrue(actual = taskUseCases.observeTasks().firstOrNull().orEmpty().isEmpty())
        assertEquals(expected = setOf(otherTask, adminTask), actual = adminUseCases.observeTasks().firstOrNull().orEmpty().toSet())
    }
}
