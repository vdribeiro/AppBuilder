package com.app.builder.ui.navigation.equipment

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.building.buildingFiltersStore
import com.app.builder.ui.feature.building.buildingLinkPickerStore
import com.app.builder.ui.feature.equipment.equipmentFiltersStore
import com.app.builder.ui.feature.user.userFiltersStore
import com.app.builder.ui.feature.user.userLinkPickerStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The equipment routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.equipmentProvider(useCases: UseCases) {
    entry<Screen.EquipmentList>(metadata = list(group = "equipment")) {
        val router = LocalRouter.current
        EquipmentListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = equipmentFiltersStore(),
            store = viewModel {
                EquipmentListScreenStore(
                    router = router,
                    state = EquipmentListScreenState(),
                    equipmentUseCases = useCases.equipmentUseCases,
                    buildingEquipmentUseCases = useCases.buildingEquipmentUseCases,
                    equipmentUserUseCases = useCases.equipmentUserUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
        )
    }
    entry<Screen.EquipmentDetail>(metadata = detail(group = "equipment")) {
        val router = LocalRouter.current
        EquipmentDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = equipmentFiltersStore(),
            buildingFiltersStore = buildingFiltersStore(),
            buildingPickerStore = viewModel(key = "building_picker") { buildingLinkPickerStore(buildingUseCases = useCases.buildingUseCases, linkable = true) },
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") { userLinkPickerStore(userUseCases = useCases.userUseCases) },
            store = viewModel {
                EquipmentDetailScreenStore(
                    state = EquipmentDetailScreenState(),
                    router = router,
                    equipmentUseCases = useCases.equipmentUseCases,
                    buildingUseCases = useCases.buildingUseCases,
                    buildingEquipmentUseCases = useCases.buildingEquipmentUseCases,
                    equipmentUserUseCases = useCases.equipmentUserUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    equipmentUuid = it.uuid,
                    new = it.new
                )
            }
        )
    }
}
