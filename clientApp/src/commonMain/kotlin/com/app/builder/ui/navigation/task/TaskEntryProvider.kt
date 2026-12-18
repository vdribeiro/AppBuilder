package com.app.builder.ui.navigation.task

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.task.taskFiltersStore
import com.app.builder.ui.feature.user.userFiltersStore
import com.app.builder.ui.feature.user.userLinkPickerStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The task routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.taskProvider(useCases: UseCases) {
    entry<Screen.TaskList>(metadata = list(group = "task")) {
        val router = LocalRouter.current
        TaskListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = taskFiltersStore(),
            store = viewModel {
                TaskListScreenStore(
                    state = TaskListScreenState(),
                    router = router,
                    taskUseCases = useCases.taskUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
        )
    }
    entry<Screen.TaskDetail>(metadata = detail(group = "task")) {
        val router = LocalRouter.current
        TaskDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = taskFiltersStore(),
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) },
            store = viewModel {
                TaskDetailScreenStore(
                    state = TaskDetailScreenState(),
                    router = router,
                    taskUseCases = useCases.taskUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    taskUuid = it.uuid,
                    new = it.new
                )
            }
        )
    }
}
