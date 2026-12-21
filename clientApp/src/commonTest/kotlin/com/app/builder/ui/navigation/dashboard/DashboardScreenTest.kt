package com.app.builder.ui.navigation.dashboard

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.task.Task
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.previewStore

class DashboardScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, dashboard = true, timePunches = true, tasks = true, equipments = true, equipmentUsers = true, jobs = true) }
    }

    /**
     * Logs the admin user in, saves [tasks] and renders the dashboard.
     *
     * @param tasks The tasks to save.
     * @return The [DashboardScreenStore] rendered.
     */
    private suspend fun ComposeUiTest.setDashboardScreen(vararg tasks: Task): DashboardScreenStore {
        val useCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        tasks.forEach { useCases.taskUseCases.upsertTask(task = it) }
        val store = store {
            DashboardScreenStore(
                state = DashboardScreenState(),
                router = router,
                authenticationUseCases = useCases.authenticationUseCases,
                timePunchUseCases = useCases.timePunchUseCases,
                taskUseCases = useCases.taskUseCases,
                equipmentUserUseCases = useCases.equipmentUserUseCases,
                jobUseCases = useCases.jobUseCases,
            )
        }
        setUI { DashboardScreen(sessionStore = previewStore(initialState = SessionState(loaded = true, account = FakeData.adminAccount)), store = store) }
        return store
    }

    /** Verifies that the dashboard shows the sections with something to show and hides the others. */
    @Test
    fun showsOnlySectionsWithSomethingToShow() = runUITest {
        val store = setDashboardScreen(Task(title = "Replace the lobby lights", userUuid = FakeData.adminUser.uuid))

        waitUntil { store.state.tasks != null }
        onNodeWithTag(testTag = "dashboard_tasks").performScrollTo().assertIsDisplayed()
        listOf("dashboard_time", "dashboard_equipments").forEach { onNodeWithTag(testTag = it).assertDoesNotExist() }
    }

    /** Verifies that the tasks section lists the current user's tasks to do and that its button opens the task list showing only them. */
    @Test
    fun tasksButtonOpensMyTasks() = runUITest {
        val task = Task(title = "Replace the lobby lights", userUuid = FakeData.adminUser.uuid)
        setDashboardScreen(task)

        waitUntil { onAllNodesWithTag(testTag = task.uuid.toString()).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag(testTag = "dashboard_tasks_open").performClick()

        waitUntil { router.backStack.lastOrNull() == Screen.TaskList }
        assertEquals(expected = true, actual = AppFile.taskPreferences.load()?.showMine)
    }

    /** Verifies that the dashboard tells there is nothing to show when every section is hidden. */
    @Test
    fun nothingToShow() = runUITest {
        ClientFlags.set { it.copy(timePunches = false, tasks = false, equipments = false, jobs = false) }
        setDashboardScreen()

        onNodeWithTag(testTag = "dashboard_empty").assertIsDisplayed()
    }

    /** Verifies that the dashboard does not tell there is nothing to show while a section shows. */
    @Test
    fun somethingToShow() = runUITest {
        val store = setDashboardScreen(Task(title = "Replace the lobby lights", userUuid = FakeData.adminUser.uuid))

        waitUntil { store.state.tasks != null }
        onNodeWithTag(testTag = "dashboard_empty").assertDoesNotExist()
    }
}
