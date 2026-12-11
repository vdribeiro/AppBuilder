package com.app.builder.ui.navigation.registry

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.component.registry.registryFiltersStore
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The registry routes, which have no add or edit actions since registries are read-only.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.registryProvider(useCases: UseCases) {
    entry<Screen.RegistryList>(metadata = list(group = "registry")) {
        val router = LocalRouter.current
        RegistryListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = registryFiltersStore(),
            store = viewModel { RegistryListScreenStore(router = router, state = RegistryListScreenState(), registryUseCases = useCases.registryUseCases) }
        )
    }
    entry<Screen.RegistryDetail>(metadata = detail(group = "registry")) {
        RegistryDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = registryFiltersStore(),
            store = viewModel { RegistryDetailScreenStore(state = RegistryDetailScreenState(), registryUseCases = useCases.registryUseCases, registryUuid = it.uuid) }
        )
    }
}
