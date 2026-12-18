package com.app.builder.ui.navigation.task

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.domain.task.Task
import com.app.builder.domain.user.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.task.TaskCard
import com.app.builder.ui.feature.task.TaskItem
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.UserLinkPicker
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Task Detail Screen, showing a single task and editing it. The user of the task can be changed only by an account that can create or edit the tasks of every user.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The task filters shared by every task screen, shown when the task list is beside this screen.
 * @param userFiltersStore The user list filters, shown in the user picker.
 * @param userPickerStore Provides the user picker state and receives its actions.
 * @param store Provides the task detail state and receives its actions.
 */
@Composable
fun TaskDetailScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    userFiltersStore: Store<FiltersState, FiltersAction>,
    userPickerStore: Store<LinkPickerState<User, UserItem>, LinkPickerAction>,
    store: Store<TaskDetailScreenState, TaskDetailScreenAction>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val task = state.item?.task
    val deleted = task?.deletedAt != null

    val router = LocalRouter.current
    val splitScreen = LocalSplitScreen.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore.takeIf { splitScreen },
                entityType = EntityType.TASK,
                ownerUuid = task?.userUuid,
                deleted = deleted,
                onAddClick = if (splitScreen && !state.editing) {
                    { router.navigate(screen = Screen.TaskDetail(uuid = uuid().toString(), new = true), option = Router.NavOption.REPLACE_LAST) }
                } else null,
                onEditClick = if (task != null && !state.editing && !deleted) {
                    { store.send(action = TaskDetailScreenAction.Edit) }
                } else null,
                onSaveClick = if (state.editing) {
                    { store.send(action = TaskDetailScreenAction.Save) }
                } else null,
                onCancelClick = if (state.editing) {
                    { store.send(action = TaskDetailScreenAction.Cancel) }
                } else null,
                onDeleteClick = if (task != null && !state.editing) {
                    { store.send(action = if (it) TaskDetailScreenAction.Delete else TaskDetailScreenAction.Restore) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.TASK) },
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(state = rememberScrollState())) {
            TaskCard(
                item = state.item,
                enabled = task != null && state.editing,
                states = state.states,
                onUserClick = task?.takeIf { state.userPickable }?.let {
                    { userPickerStore.send(action = LinkPickerAction.Open(picked = setOf(it.userUuid))) }
                },
                onTitleChange = { store.send(action = TaskDetailScreenAction.ChangeTitle(title = it)) },
                onDescriptionChange = { store.send(action = TaskDetailScreenAction.ChangeDescription(description = it)) },
                onStateChange = { store.send(action = TaskDetailScreenAction.ChangeState(state = it)) },
            )
        }
    }
    UserLinkPicker(
        store = userPickerStore,
        filtersStore = userFiltersStore,
        title = "task_pick_user",
        onConfirm = { users -> users.firstOrNull()?.let { store.send(action = TaskDetailScreenAction.ChangeUser(userUuid = it.uuid)) } }
    )
}

@PreviewLightDark
@Composable
private fun TaskDetailScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "task_title" to "Title",
            "task_user_name" to "User Name"
        )
    )
    val task = Task(
        title = "Big Title",
        description = "A description lalala",
        userUuid = uuid()
    )
    TaskDetailScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        userFiltersStore = previewStore(initialState = FiltersState()),
        userPickerStore = previewStore(initialState = LinkPickerState()),
        store = previewStore(
            initialState = TaskDetailScreenState(
                item = TaskItem(task = task, userName = "Vitor Ribeiro")
            )
        )
    )
}
