package com.app.builder.ui.navigation.material

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.building.buildingFiltersStore
import com.app.builder.ui.feature.building.buildingLinkPickerStore
import com.app.builder.ui.feature.material.materialFiltersStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The material routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.materialProvider(useCases: UseCases) {
    entry<Screen.MaterialList>(metadata = list(group = "material")) {
        val router = LocalRouter.current
        MaterialListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = materialFiltersStore(),
            store = viewModel { MaterialListScreenStore(router = router, state = MaterialListScreenState(), materialUseCases = useCases.materialUseCases, buildingMaterialUseCases = useCases.buildingMaterialUseCases) }
        )
    }
    entry<Screen.MaterialDetail>(metadata = detail(group = "material")) {
        val router = LocalRouter.current
        MaterialDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = materialFiltersStore(),
            buildingFiltersStore = buildingFiltersStore(),
            buildingPickerStore = viewModel(key = "building_picker") { buildingLinkPickerStore(buildingUseCases = useCases.buildingUseCases, linkable = true) },
            store = viewModel {
                MaterialDetailScreenStore(
                    state = MaterialDetailScreenState(),
                    router = router,
                    materialUseCases = useCases.materialUseCases,
                    buildingUseCases = useCases.buildingUseCases,
                    buildingMaterialUseCases = useCases.buildingMaterialUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    materialUuid = it.uuid,
                    new = it.new
                )
            }
        )
    }
}
