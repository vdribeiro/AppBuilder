package com.app.builder.ui.navigation.task

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.task.Task
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.user.userLinkPickerStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class TaskDetailScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, tasks = true, buildings = true, equipments = true, materials = true) }
    }

    /**
     * Stores [task] as the admin, then logs in with [credentials].
     *
     * @param credentials The credentials to log in with once the task is stored.
     * @param task The task to store.
     * @return The admin's [UseCases].
     */
    private suspend fun storedTaskUseCases(credentials: UserCredentials = FakeData.adminCredentials, task: Task = FakeData.task): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.taskUseCases.upsertTask(task = task)
        if (credentials != FakeData.adminCredentials) useCases.authenticationUseCases.login(credentials = credentials)
        return useCases
    }

    /**
     * Renders the task detail screen of the task with [taskUuid] with an action bar offering every task detail action, as the task entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @param taskUuid The UUID of the task to display.
     * @param new Whether the task is new and not stored yet.
     * @return The [TaskDetailScreenStore] and the [SessionStore] rendered.
     */
    private fun ComposeUiTest.setTaskDetailScreen(useCases: UseCases, taskUuid: Uuid = FakeData.task.uuid, new: Boolean = false): Pair<TaskDetailScreenStore, SessionStore> {
        val store = store {
            TaskDetailScreenStore(
                state = TaskDetailScreenState(),
                router = router,
                taskUseCases = useCases.taskUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                taskUuid = taskUuid.toString(),
                new = new
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }
        val userPickerStore = store { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) }

        setUI {
            TaskDetailScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                userFiltersStore = filtersStore,
                userPickerStore = userPickerStore,
                store = store,
            )
        }

        return store to sessionStore
    }

    /** Verifies that the task detail screen displays the title and description of the loaded task. */
    @Test
    fun taskDetailScreen() = runUITest {
        val useCases = storedTaskUseCases()

        val store = store {
            TaskDetailScreenStore(
                state = TaskDetailScreenState(),
                router = router,
                taskUseCases = useCases.taskUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                taskUuid = FakeData.task.uuid.toString()
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }
        val userPickerStore = store { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) }

        setUI {
            TaskDetailScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                userFiltersStore = filtersStore,
                userPickerStore = userPickerStore,
                store = store,
            )
        }

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.item != null }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNode(matcher = isSelected() and hasText(text = "navigation_task")).assertIsDisplayed()

        onNodeWithText(text = "task_title").assertIsDisplayed()
        onNodeWithText(text = FakeData.task.title).assertIsDisplayed()
        onNodeWithText(text = "task_description").assertIsDisplayed()
        onNodeWithText(text = FakeData.task.description).assertIsDisplayed()
    }

    /** Verifies that a user with write permission views the task read only, with the edit and delete buttons available. */
    @Test
    fun viewTask() = runUITest {
        val [store, sessionStore] = setTaskDetailScreen(useCases = storedTaskUseCases())

        waitUntil { store.state.item != null && sessionStore.state.account != null }
        assertFalse(actual = store.state.editing)
        onNodeWithText(text = FakeData.task.title).assert(matcher = !hasSetTextAction())
        onNodeWithText(text = FakeData.task.description).assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
        onNodeWithTag(testTag = "action_cancel").assertDoesNotExist()
    }

    /** Verifies that a user with only read permission views the task read only, without any of the edit buttons. */
    @Test
    fun readOnlyTask() = runUITest {
        val [store, sessionStore] = setTaskDetailScreen(useCases = storedTaskUseCases(credentials = FakeData.credentials))

        waitUntil { store.state.item != null && sessionStore.state.user?.name == FakeData.user.name }
        onNodeWithText(text = FakeData.task.title).assert(matcher = !hasSetTextAction())
        onNodeWithText(text = FakeData.task.description).assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
        onNodeWithTag(testTag = "action_cancel").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that the viewed task follows the changes to the stored task. */
    @Test
    fun viewFollowsTask() = runUITest {
        val useCases = storedTaskUseCases()
        val [store, _] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        useCases.taskUseCases.upsertTask(task = FakeData.task.copy(title = "Remote title"))

        waitUntil { store.state.item?.task?.title == "Remote title" }
        onNodeWithText(text = "Remote title").assertIsDisplayed()
    }

    /** Verifies that the edit button makes the task editable, swaps the buttons and stops following the stored task. */
    @Test
    fun editTask() = runUITest {
        val useCases = storedTaskUseCases()
        val [store, _] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }

        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()

        onNodeWithText(text = FakeData.task.title).assertIsEnabled().performTextReplacement(text = "New title")
        onNodeWithText(text = FakeData.task.description).assertIsEnabled().performTextReplacement(text = "New description")
        waitForIdle()

        useCases.taskUseCases.upsertTask(task = FakeData.task.copy(title = "Remote title"))
        useCases.taskUseCases.observeTask(uuid = FakeData.task.uuid).first { it?.title == "Remote title" }
        waitForIdle()

        assertEquals(expected = "New title", actual = store.state.item?.task?.title)
        assertEquals(expected = "New description", actual = store.state.item?.task?.description)
    }

    /** Verifies that the save button persists the edits and goes back to viewing the task. */
    @Test
    fun saveTask() = runUITest {
        val useCases = storedTaskUseCases()
        val [store, _] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithText(text = FakeData.task.title).performTextReplacement(text = "New title")
        onNodeWithText(text = FakeData.task.description).performTextReplacement(text = "New description")
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val saved = useCases.taskUseCases.observeTask(uuid = FakeData.task.uuid).first { it?.title == "New title" }
        assertEquals(expected = "New description", actual = saved?.description)
        onNodeWithText(text = "New title").assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
    }

    /** Verifies that the cancel button discards the edits, reloads the stored task and goes back to viewing it. */
    @Test
    fun cancelEdit() = runUITest {
        val useCases = storedTaskUseCases()
        val [store, _] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithText(text = FakeData.task.title).performTextReplacement(text = "New title")
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { !store.state.editing }

        waitUntil { store.state.item?.task?.title == FakeData.task.title }
        onNodeWithText(text = FakeData.task.title).assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertDoesNotExist()
        val stored = useCases.taskUseCases.observeTask(uuid = FakeData.task.uuid).first()
        assertEquals(expected = FakeData.task.title, actual = stored?.title)
    }

    /** Verifies that the delete action soft deletes the task, bumping its modification time, and navigates back. */
    @Test
    fun deleteTask() = runUITest {
        val useCases = storedTaskUseCases()

        router.navigate(screen = Screen.TaskList, option = Router.NavOption.ADD)
        router.navigate(screen = Screen.TaskDetail(uuid = FakeData.task.uuid.toString()), option = Router.NavOption.ADD)

        val [store, _] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(expected = listOf<Any>(Screen.TaskList), actual = router.backStack.toList())
        val deleted = useCases.taskUseCases.observeTask(uuid = FakeData.task.uuid).first()
        assertNotNull(actual = deleted?.deletedAt)
        assertEquals(expected = deleted.deletedAt, actual = deleted.modifiedAt)
    }

    /** Verifies that a deleted task hides edit, and that its delete toggle restores it, clearing its deletion, bumping its modification time, keeping viewing it and showing edit again. */
    @Test
    fun restoreTask() = runUITest {
        val useCases = storedTaskUseCases()
        val deletedTask = FakeData.task.copy(deletedAt = now())
        useCases.taskUseCases.upsertTask(task = deletedTask)
        val [store, _] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item?.task?.deletedAt != null }
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed().performClick()
        waitUntil { store.state.item?.task?.deletedAt == null }

        val restored = useCases.taskUseCases.observeTask(uuid = FakeData.task.uuid).first { it?.deletedAt == null }
        assertTrue(actual = restored!!.modifiedAt > deletedTask.modifiedAt)
        assertTrue(actual = router.backStack.isEmpty())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
    }

    /** Verifies that the edit and delete buttons stay hidden while the task is not loaded, here because it does not exist. */
    @Test
    fun missingTask() = runUITest {
        val useCases = storedTaskUseCases()
        val [store, sessionStore] = setTaskDetailScreen(useCases = useCases, taskUuid = uuid())

        waitUntil { sessionStore.state.account != null }
        waitForIdle()
        assertNull(actual = store.state.item)
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that a new task opens in edit mode, with only the save and cancel buttons, and is not stored yet. */
    @Test
    fun newTask() = runUITest {
        val useCases = storedTaskUseCases()
        val taskUuid = uuid()
        val [store, _] = setTaskDetailScreen(useCases = useCases, taskUuid = taskUuid, new = true)

        waitUntil { store.state.item != null }
        assertTrue(actual = store.state.editing)
        assertTrue(actual = store.state.new)
        assertEquals(expected = taskUuid, actual = store.state.item?.task?.uuid)
        onAllNodes(matcher = hasSetTextAction()).onFirst().assertIsEnabled()
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
        assertNull(actual = useCases.taskUseCases.observeTask(uuid = taskUuid).first())
    }

    /** Verifies that saving a new task stores it and goes back to viewing it. */
    @Test
    fun saveNewTask() = runUITest {
        val useCases = storedTaskUseCases()
        val taskUuid = uuid()
        val [store, _] = setTaskDetailScreen(useCases = useCases, taskUuid = taskUuid, new = true)

        waitUntil { store.state.item != null }
        onAllNodes(matcher = hasSetTextAction()).onFirst().performTextReplacement(text = "New title")
        waitUntil { store.state.item?.task?.title == "New title" }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        assertFalse(actual = store.state.new)
        val saved = useCases.taskUseCases.observeTask(uuid = taskUuid).first { it != null }
        assertEquals(expected = "New title", actual = saved?.title)
        onNodeWithText(text = "New title").assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
    }

    /** Verifies that canceling a new task leaves the screen without storing it. */
    @Test
    fun cancelNewTask() = runUITest {
        val useCases = storedTaskUseCases()
        val taskUuid = uuid()

        router.navigate(screen = Screen.TaskList, option = Router.NavOption.ADD)
        router.navigate(screen = Screen.TaskDetail(uuid = taskUuid.toString(), new = true), option = Router.NavOption.ADD)

        val [store, _] = setTaskDetailScreen(useCases = useCases, taskUuid = taskUuid, new = true)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { router.backStack.size == 1 }

        assertEquals(expected = listOf<Any>(Screen.TaskList), actual = router.backStack.toList())
        assertNull(actual = useCases.taskUseCases.observeTask(uuid = taskUuid).first())
    }

    /** Verifies that the task state is shown, can't be changed while viewing, and is saved when changed while editing. */
    @Test
    fun changeState() = runUITest {
        val useCases = storedTaskUseCases()
        val [store, _] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithText(text = "task_state").assertIsDisplayed()
        onNodeWithText(text = "task_state_todo").assertIsDisplayed()
        onNodeWithText(text = "task_state_complete").assertDoesNotExist()

        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithText(text = "task_state_complete").assertIsEnabled().performClick()
        waitUntil { store.state.item?.task?.state == Task.State.COMPLETE }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val saved = useCases.taskUseCases.observeTask(uuid = FakeData.task.uuid).first { it?.state == Task.State.COMPLETE }
        assertEquals(expected = Task.State.COMPLETE, actual = saved?.state)
    }

    /** Verifies that the metadata section starts collapsed, and that its expand button and its header row each expand and collapse its entries. */
    @Test
    fun metadataSectionExpandsAndCollapses() = runUITest {
        val [store] = setTaskDetailScreen(useCases = storedTaskUseCases())

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "section_metadata").assertExists()
        onNodeWithText(text = FakeData.task.uuid.toString()).assertDoesNotExist()

        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        onNodeWithText(text = FakeData.task.uuid.toString()).assertExists()
        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        onNodeWithText(text = FakeData.task.uuid.toString()).assertDoesNotExist()

        onNodeWithTag(testTag = "section_metadata_header").performScrollTo().performClick()
        onNodeWithText(text = FakeData.task.uuid.toString()).assertExists()
        onNodeWithTag(testTag = "section_metadata_header").performScrollTo().performClick()
        onNodeWithText(text = FakeData.task.uuid.toString()).assertDoesNotExist()
    }

    /**
     * Makes [FakeData.credentials] log in to an account granted [actions] on its own tasks alone.
     *
     * @param actions The task actions granted on the tasks assigned to the user.
     */
    private fun grantOwnTasks(vararg actions: PermissionAction) {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.TASK to actions.associateWith { PermissionScope.MINE }))
        mockServer.logins = mockServer.logins + (FakeData.credentials to FakeData.authentication.copy(account = account))
    }

    /** Verifies that a user that reads and edits only its own tasks edits a task assigned to it, without the delete button and without the chip that changes its user. */
    @Test
    fun ownTaskIsEditable() = runUITest {
        grantOwnTasks(PermissionAction.READ, PermissionAction.EDIT)
        val useCases = storedTaskUseCases(credentials = FakeData.credentials, task = FakeData.task.copy(userUuid = FakeData.user.uuid))
        val [store, sessionStore] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item?.userName == FakeData.user.name && sessionStore.state.user?.name == FakeData.user.name }
        onNodeWithTag(testTag = "task_user_name").assertExists()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed().performClick()

        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "task_user_pick").assertDoesNotExist()
        onNodeWithTag(testTag = "task_user_name").assertExists()
    }

    /** Verifies that a user that only reads tasks views a task assigned to another user read only. */
    @Test
    fun taskOfAnotherUserIsReadOnly() = runUITest {
        val useCases = storedTaskUseCases(credentials = FakeData.credentials, task = FakeData.task.copy(userUuid = FakeData.adminUser.uuid))
        val [store, sessionStore] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null && sessionStore.state.user?.name == FakeData.user.name }
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that a user that edits the tasks of every user gets the chip that changes the user while editing, and that changing the user names it and saves it. */
    @Test
    fun editTaskUser() = runUITest {
        val useCases = storedTaskUseCases()
        val [store, sessionStore] = setTaskDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null && sessionStore.state.user != null }
        onNodeWithTag(testTag = "task_user_pick").assertDoesNotExist()
        onNodeWithTag(testTag = "action_edit").performClick()

        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "task_user_pick").performScrollTo().assertIsDisplayed()

        store.send(action = TaskDetailScreenAction.ChangeUser(userUuid = FakeData.adminUser.uuid))
        waitUntil { store.state.item?.userName == FakeData.adminUser.name }
        assertEquals(expected = FakeData.adminUser.uuid, actual = store.state.item?.task?.userUuid)

        onNodeWithTag(testTag = "action_save").performClick()
        val saved = useCases.taskUseCases.observeTask(uuid = FakeData.task.uuid).first { it?.userUuid == FakeData.adminUser.uuid }
        assertEquals(expected = FakeData.adminUser.uuid, actual = saved?.userUuid)
    }

    /** Verifies that a new task starts assigned to the current user, with the chip that changes its user when it creates the tasks of every user. */
    @Test
    fun newTaskIsAssignedToTheCurrentUser() = runUITest {
        val useCases = storedTaskUseCases()
        val [store, _] = setTaskDetailScreen(useCases = useCases, taskUuid = uuid(), new = true)

        waitUntil { store.state.item != null && store.state.userPickable }
        assertEquals(expected = FakeData.adminUser.uuid, actual = store.state.item?.task?.userUuid)
        onNodeWithTag(testTag = "task_user_pick").performScrollTo().assertIsDisplayed()
    }

    /** Verifies that a new task of a user that creates only its own tasks has no chip that changes its user. */
    @Test
    fun newOwnTaskKeepsTheCurrentUser() = runUITest {
        grantOwnTasks(PermissionAction.READ, PermissionAction.CREATE)
        val useCases = storedTaskUseCases(credentials = FakeData.credentials)
        val [store, _] = setTaskDetailScreen(useCases = useCases, taskUuid = uuid(), new = true)

        waitUntil { store.state.item != null }
        assertEquals(expected = FakeData.user.uuid, actual = store.state.item?.task?.userUuid)
        assertFalse(actual = store.state.userPickable)
        onNodeWithTag(testTag = "task_user_pick").assertDoesNotExist()
    }
}
