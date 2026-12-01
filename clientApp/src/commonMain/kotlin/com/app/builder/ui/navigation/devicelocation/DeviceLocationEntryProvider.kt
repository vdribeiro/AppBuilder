package com.app.builder.ui.navigation.devicelocation

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.component.devicelocation.deviceLocationFiltersStore
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.component.user.userFiltersStore
import com.app.builder.ui.component.user.userLinkPickerStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.SplitSceneStrategy.Companion.split

/**
 * The device location routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.deviceLocationProvider(useCases: UseCases) {
    entry<Screen.DeviceLocationList>(metadata = split()) {
        val router = LocalRouter.current
        DeviceLocationListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = deviceLocationFiltersStore(),
            store = viewModel {
                DeviceLocationListScreenStore(
                    state = DeviceLocationListScreenState(),
                    router = router,
                    deviceLocationUseCases = useCases.deviceLocationUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
        )
    }
    entry<Screen.DeviceLocationDetail>(metadata = split()) {
        val router = LocalRouter.current
        DeviceLocationDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = deviceLocationFiltersStore(),
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) },
            store = viewModel {
                DeviceLocationDetailScreenStore(
                    state = DeviceLocationDetailScreenState(),
                    router = router,
                    deviceLocationUseCases = useCases.deviceLocationUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    deviceLocationUuid = it.uuid
                )
            }
        )
    }
}
