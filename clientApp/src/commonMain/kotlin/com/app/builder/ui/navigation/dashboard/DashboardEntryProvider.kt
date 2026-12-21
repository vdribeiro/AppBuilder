package com.app.builder.ui.navigation.dashboard

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen

/**
 * The dashboard routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.dashboardProvider(useCases: UseCases) {
    entry<Screen.Dashboard> {
        val router = LocalRouter.current
        DashboardScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            store = viewModel {
                DashboardScreenStore(
                    state = DashboardScreenState(),
                    router = router,
                    authenticationUseCases = useCases.authenticationUseCases,
                    timePunchUseCases = useCases.timePunchUseCases,
                    taskUseCases = useCases.taskUseCases,
                    equipmentUserUseCases = useCases.equipmentUserUseCases,
                    jobUseCases = useCases.jobUseCases,
                )
            },
        )
    }
}
