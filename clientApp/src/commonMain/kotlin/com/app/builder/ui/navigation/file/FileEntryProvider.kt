package com.app.builder.ui.navigation.file

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.file.fileFiltersStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The file routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.fileProvider(useCases: UseCases) {
    entry<Screen.FileList>(metadata = list(group = "file")) {
        val router = LocalRouter.current
        FileListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = fileFiltersStore(),
            store = viewModel {
                FileListScreenStore(
                    state = FileListScreenState(),
                    router = router,
                    fileUseCases = useCases.fileUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
        )
    }
    entry<Screen.FileDetail>(metadata = detail(group = "file")) {
        val router = LocalRouter.current
        FileDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = fileFiltersStore(),
            store = viewModel {
                FileDetailScreenStore(
                    state = FileDetailScreenState(),
                    router = router,
                    fileUseCases = useCases.fileUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    fileUuid = it.uuid
                )
            }
        )
    }
}
