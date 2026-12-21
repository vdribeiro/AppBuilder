package com.app.builder.ui.navigation.registry

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.registry.registryFiltersStore
import com.app.builder.ui.feature.registry.registryUserLinkPickerStore
import com.app.builder.ui.feature.user.userFiltersStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The registry routes, which have no add or edit actions since registries are read-only, and the registry report.
 *
 * @param useCases The use cases.
 * @param reports Whether the registry report is registered.
 */
fun EntryProviderScope<NavKey>.registryProvider(useCases: UseCases, reports: Boolean) {
    entry<Screen.RegistryList>(metadata = list(group = "registry")) {
        val router = LocalRouter.current
        RegistryListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = registryFiltersStore(),
            store = viewModel { RegistryListScreenStore(router = router, state = RegistryListScreenState(), registryUseCases = useCases.registryUseCases, authenticationUseCases = useCases.authenticationUseCases) }
        )
    }
    entry<Screen.RegistryDetail>(metadata = detail(group = "registry")) {
        RegistryDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = registryFiltersStore(),
            store = viewModel { RegistryDetailScreenStore(state = RegistryDetailScreenState(), registryUseCases = useCases.registryUseCases, registryUuid = it.uuid) }
        )
    }
    if (reports) entry<Screen.RegistryReport>(metadata = detail(group = "registry")) {
        val router = LocalRouter.current
        RegistryReportScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = registryFiltersStore(),
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") { registryUserLinkPickerStore(userUseCases = useCases.userUseCases, registryUseCases = useCases.registryUseCases, single = true) },
            store = viewModel {
                RegistryReportScreenStore(
                    state = RegistryReportScreenState(),
                    router = router,
                    registryUseCases = useCases.registryUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
        )
    }
}
