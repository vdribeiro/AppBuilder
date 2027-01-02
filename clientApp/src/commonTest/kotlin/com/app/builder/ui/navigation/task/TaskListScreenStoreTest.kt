package com.app.builder.ui.navigation.task

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.task.Task
import com.app.builder.domain.task.Task.Property
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.task.TaskItem
import com.app.builder.ui.navigation.Screen

class TaskListScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** A live task, modified in 2020. */
    private val alpha = Task(
        modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
        title = "Alpha",
        userUuid = uuid(),
        description = "first",
    )

    /** A live task, modified in 2021. */
    private val beta = Task(
        modifiedAt = Instant.parse(input = "2021-06-01T00:00:00Z"),
        title = "Beta",
        userUuid = uuid(),
        description = "second",
    )

    /** A deleted task, modified in 2019 and deleted in 2021, which the list never shows. */
    private val gamma = Task(
        modifiedAt = Instant.parse(input = "2019-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
        title = "Gamma",
        userUuid = uuid(),
        description = "third",
    )

    /** Every [Property] name, so every property is searchable and visible unless a test narrows it. */
    private val allProperties = Property.entries.map { it.name }

    /**
     * Seeds [alpha], [beta] and [gamma], saves [preferences] as the task preferences, and waits for the store to list [count] tasks.
     *
     * @param preferences The action bar data the store filters and sorts with.
     * @param count The number of tasks the store is expected to list.
     * @return The state listing them.
     */
    private suspend fun listedState(preferences: ActionBarFile.Data, count: Int): TaskListScreenState {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.taskUseCases.upsertTask(task = alpha)
        authenticatedUseCases.taskUseCases.upsertTask(task = beta)
        authenticatedUseCases.taskUseCases.upsertTask(task = gamma)
        AppFile.taskPreferences.save { preferences }

        val store = store {
            TaskListScreenStore(
                state = TaskListScreenState(),
                router = router,
                taskUseCases = authenticatedUseCases.taskUseCases,
                userUseCases = authenticatedUseCases.userUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        return store.stateFlow.first { it.tasks.size == count }
    }

    /** Verifies that each listed task carries the name of the user it is assigned to, or none when the user is unknown, and that the user name is searchable. */
    @Test
    fun listsTheNameOfTheUser() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val assigned = alpha.copy(userUuid = FakeData.adminUser.uuid)
        authenticatedUseCases.taskUseCases.upsertTask(task = assigned)
        authenticatedUseCases.taskUseCases.upsertTask(task = beta)
        AppFile.taskPreferences.save { ActionBarFile.Data(sortProperty = Property.TITLE.name, sortAscending = true, searchableProperties = allProperties, visibleProperties = allProperties) }

        val store = store {
            TaskListScreenStore(
                state = TaskListScreenState(),
                router = router,
                taskUseCases = authenticatedUseCases.taskUseCases,
                userUseCases = authenticatedUseCases.userUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        val listed = store.stateFlow.first { state -> state.tasks.size == 2 && state.tasks.any { it.userName != null } }.tasks
        assertEquals(expected = listOf(TaskItem(task = assigned, userName = FakeData.adminUser.name), TaskItem(task = beta)), actual = listed)

        AppFile.taskPreferences.save { ActionBarFile.Data(search = FakeData.adminUser.name, sortProperty = Property.TITLE.name, searchableProperties = listOf(Property.USER_NAME.name), visibleProperties = allProperties) }
        assertEquals(expected = listOf(element = assigned), actual = store.stateFlow.first { it.tasks.size == 1 }.tasks.map { it.task })
    }

    /**
     * Lists the tasks of [listedState].
     *
     * @param preferences The action bar data the store filters and sorts with.
     * @param count The number of tasks the store is expected to list.
     * @return The listed [TaskItem]s, in display order.
     */
    private suspend fun listedTasks(preferences: ActionBarFile.Data, count: Int): List<TaskItem> = listedState(preferences = preferences, count = count).tasks

    /**
     * Lists the tasks matching [search] within [searchableProperties].
     *
     * @param search The search text.
     * @param searchableProperties The property names to search within.
     * @return The titles of the matching tasks.
     */
    private suspend fun search(search: String, vararg searchableProperties: Property): List<String?> = listedTasks(
        preferences = ActionBarFile.Data(
            search = search,
            searchableProperties = searchableProperties.map { it.name },
            visibleProperties = allProperties,
        ),
        count = 1
    ).map { it.task.title }

    /**
     * Lists every task sorted by [sortProperty].
     *
     * @param sortProperty The property name to sort by.
     * @param sortAscending Whether to sort in ascending order.
     * @return The titles of the tasks, in display order.
     */
    private suspend fun sort(sortProperty: String, sortAscending: Boolean): List<String?> = listedTasks(
        preferences = ActionBarFile.Data(
            sortProperty = sortProperty,
            sortAscending = sortAscending,
            visibleProperties = allProperties,
        ),
        count = 2
    ).map { it.task.title }

    /** Verifies that a search matches the task's title, ignoring case. */
    @Test
    fun searchMatchesTitle() = runUnitTest {
        assertEquals(expected = listOf("Alpha"), actual = search(search = "ALP", Property.TITLE))
    }

    /** Verifies that a search matches the task's description. */
    @Test
    fun searchMatchesDescription() = runUnitTest {
        assertEquals(expected = listOf("Beta"), actual = search(search = "second", Property.DESCRIPTION))
    }

    /** Verifies that a search matches the task's modification time. */
    @Test
    fun searchMatchesModifiedAt() = runUnitTest {
        assertEquals(expected = listOf("Alpha"), actual = search(search = "2020", Property.MODIFIED_AT))
    }

    /** Verifies that a property the search does not support never matches, leaving the supported ones to decide. */
    @Test
    fun searchIgnoresUnsupportedProperties() = runUnitTest {
        assertEquals(expected = listOf("Beta"), actual = search(search = "Beta", Property.STATE, Property.TITLE))
    }

    /** Verifies that tasks are sorted by modification time in both directions. */
    @Test
    fun sortByModifiedAt() = runUnitTest {
        assertEquals(expected = listOf("Alpha", "Beta"), actual = sort(sortProperty = Property.MODIFIED_AT.name, sortAscending = true))
        assertEquals(expected = listOf("Beta", "Alpha"), actual = sort(sortProperty = Property.MODIFIED_AT.name, sortAscending = false))
    }

    /** Verifies that tasks are sorted by title. */
    @Test
    fun sortByTitle() = runUnitTest {
        assertEquals(expected = listOf("Beta", "Alpha"), actual = sort(sortProperty = Property.TITLE.name, sortAscending = false))
    }

    /** Verifies that tasks are sorted by description. */
    @Test
    fun sortByDescription() = runUnitTest {
        assertEquals(expected = listOf("Alpha", "Beta"), actual = sort(sortProperty = Property.DESCRIPTION.name, sortAscending = true))
    }

    /** Verifies that a property the sort does not support lists every task without sorting them. */
    @Test
    fun sortIgnoresUnsupportedProperties() = runUnitTest {
        assertEquals(expected = setOf("Alpha", "Beta"), actual = sort(sortProperty = Property.STATE.name, sortAscending = true).toSet())
    }

    /** Verifies that only the visible properties are reported, ignoring unknown names, while the listed tasks stay whole. */
    @Test
    fun visiblePropertiesAreReported() = runUnitTest {
        val state = listedState(preferences = ActionBarFile.Data(visibleProperties = listOf("UNKNOWN", Property.TITLE.name, Property.STATE.name)), count = 2)

        assertEquals(expected = setOf(Property.TITLE, Property.STATE), actual = state.visibleProperties)
        assertEquals(expected = setOf(alpha.description, beta.description), actual = state.tasks.map { it.task.description }.toSet())
    }

    /** Verifies that deleted tasks are not listed. */
    @Test
    fun deletedTasksAreLeftOut() = runUnitTest {
        val items = listedTasks(preferences = ActionBarFile.Data(visibleProperties = allProperties), count = 2)

        assertEquals(expected = setOf("Alpha", "Beta"), actual = items.map { it.task.title }.toSet())
    }

    /** Verifies that the task of the detail screen in the back stack is reported as the selected task. */
    @Test
    fun selectedTaskIsReported() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        router.navigate(screen = Screen.TaskList)
        router.navigate(screen = Screen.TaskDetail(uuid = alpha.uuid.toString()))

        val store = store {
            TaskListScreenStore(
                state = TaskListScreenState(),
                router = router,
                taskUseCases = authenticatedUseCases.taskUseCases,
                userUseCases = authenticatedUseCases.userUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        val state = store.stateFlow.first { it.selectedTaskUuid != null }

        assertEquals(expected = alpha.uuid.toString(), actual = state.selectedTaskUuid)
    }
}
