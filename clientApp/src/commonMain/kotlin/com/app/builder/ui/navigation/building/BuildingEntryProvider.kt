package com.app.builder.ui.navigation.building

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.building.buildingFiltersStore
import com.app.builder.ui.feature.equipment.equipmentFiltersStore
import com.app.builder.ui.feature.equipment.equipmentLinkPickerStore
import com.app.builder.ui.feature.material.materialFiltersStore
import com.app.builder.ui.feature.material.materialLinkPickerStore
import com.app.builder.ui.feature.user.userFiltersStore
import com.app.builder.ui.feature.user.userLinkPickerStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The building routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.buildingProvider(useCases: UseCases) {
    entry<Screen.BuildingList>(metadata = list(group = "building")) {
        val router = LocalRouter.current
        BuildingListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = buildingFiltersStore(),
            store = viewModel {
                BuildingListScreenStore(
                    router = router,
                    state = BuildingListScreenState(),
                    buildingUseCases = useCases.buildingUseCases,
                    buildingEquipmentUseCases = useCases.buildingEquipmentUseCases,
                    buildingMaterialUseCases = useCases.buildingMaterialUseCases,
                    buildingUserUseCases = useCases.buildingUserUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
        )
    }
    entry<Screen.BuildingDetail>(metadata = detail(group = "building")) {
        val router = LocalRouter.current
        BuildingDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = buildingFiltersStore(),
            equipmentFiltersStore = equipmentFiltersStore(),
            equipmentPickerStore = viewModel(key = "equipment_picker") { equipmentLinkPickerStore(equipmentUseCases = useCases.equipmentUseCases) },
            materialFiltersStore = materialFiltersStore(),
            materialPickerStore = viewModel(key = "material_picker") { materialLinkPickerStore(materialUseCases = useCases.materialUseCases) },
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") { userLinkPickerStore(userUseCases = useCases.userUseCases) },
            store = viewModel {
                BuildingDetailScreenStore(
                    state = BuildingDetailScreenState(),
                    router = router,
                    buildingUseCases = useCases.buildingUseCases,
                    buildingEquipmentUseCases = useCases.buildingEquipmentUseCases,
                    buildingMaterialUseCases = useCases.buildingMaterialUseCases,
                    buildingUserUseCases = useCases.buildingUserUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    buildingUuid = it.uuid,
                    new = it.new
                )
            }
        )
    }
}
