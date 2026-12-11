package com.app.builder.ui.navigation.report

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.component.user.userFiltersStore
import com.app.builder.ui.component.user.userLinkPickerStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The report routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.reportProvider(useCases: UseCases) {
    entry<Screen.ReportList>(metadata = list(group = "report")) {
        ReportListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
        )
    }
    entry<Screen.ReportDetail>(metadata = detail(group = "report")) {
        when (it.report) {
            ReportType.WORKING_HOURS -> WorkingHoursReportScreen(
                sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
                userFiltersStore = userFiltersStore(),
                userPickerStore = viewModel(key = "user_picker") { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) },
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
}
