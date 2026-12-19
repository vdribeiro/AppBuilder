package com.app.builder.ui.navigation.timepunch

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.timepunch.timePunchFiltersStore
import com.app.builder.ui.feature.timepunch.timePunchUserLinkPickerStore
import com.app.builder.ui.feature.user.userFiltersStore
import com.app.builder.ui.feature.user.userLinkPickerStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The time punch routes.
 *
 * @param useCases The use cases.
 * @param reports Whether the working hours report is registered.
 */
fun EntryProviderScope<NavKey>.timePunchProvider(useCases: UseCases, reports: Boolean) {
    entry<Screen.TimePunchList>(metadata = list(group = "time_punch")) {
        val router = LocalRouter.current
        TimePunchListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = timePunchFiltersStore(),
            store = viewModel {
                TimePunchListScreenStore(
                    state = TimePunchListScreenState(),
                    router = router,
                    timePunchUseCases = useCases.timePunchUseCases,
                    deviceLocationUseCases = useCases.deviceLocationUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
        )
    }
    entry<Screen.TimePunchDetail>(metadata = detail(group = "time_punch")) {
        val router = LocalRouter.current
        TimePunchDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = timePunchFiltersStore(),
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) },
            store = viewModel {
                TimePunchDetailScreenStore(
                    state = TimePunchDetailScreenState(),
                    router = router,
                    timePunchUseCases = useCases.timePunchUseCases,
                    userUseCases = useCases.userUseCases,
                    deviceLocationUseCases = useCases.deviceLocationUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    timePunchUuid = it.uuid,
                    new = it.new
                )
            }
        )
    }
    if (reports) entry<Screen.TimePunchReport>(metadata = detail(group = "time_punch")) {
        WorkingHoursReportScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = timePunchFiltersStore(),
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") { timePunchUserLinkPickerStore(userUseCases = useCases.userUseCases, timePunchUseCases = useCases.timePunchUseCases, single = true) },
            store = viewModel {
                WorkingHoursReportScreenStore(
                    state = WorkingHoursReportScreenState(),
                    timePunchUseCases = useCases.timePunchUseCases,
                    deviceLocationUseCases = useCases.deviceLocationUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
        )
    }
}
