package com.app.builder.ui.navigation.nfc

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.building.buildingFiltersStore
import com.app.builder.ui.feature.building.buildingLinkPickerStore
import com.app.builder.ui.feature.devicelocation.deviceLocationFiltersStore
import com.app.builder.ui.feature.devicelocation.deviceLocationLinkPickerStore
import com.app.builder.ui.feature.equipment.equipmentFiltersStore
import com.app.builder.ui.feature.equipment.equipmentLinkPickerStore
import com.app.builder.ui.feature.material.materialFiltersStore
import com.app.builder.ui.feature.material.materialLinkPickerStore
import com.app.builder.ui.feature.task.taskFiltersStore
import com.app.builder.ui.feature.task.taskLinkPickerStore
import com.app.builder.ui.feature.timepunch.timePunchFiltersStore
import com.app.builder.ui.feature.timepunch.timePunchLinkPickerStore
import com.app.builder.ui.feature.user.accountLinkPickerStore
import com.app.builder.ui.feature.user.userFiltersStore
import com.app.builder.ui.feature.user.userLinkPickerStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.Screen

/**
 * The nfc routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.nfcProvider(useCases: UseCases) {
    entry<Screen.NFC> {
        NfcScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            buildingFiltersStore = buildingFiltersStore(),
            buildingPickerStore = viewModel(key = "building_picker") { buildingLinkPickerStore(buildingUseCases = useCases.buildingUseCases, single = true) },
            equipmentFiltersStore = equipmentFiltersStore(),
            equipmentPickerStore = viewModel(key = "equipment_picker") { equipmentLinkPickerStore(equipmentUseCases = useCases.equipmentUseCases, single = true) },
            materialFiltersStore = materialFiltersStore(),
            materialPickerStore = viewModel(key = "material_picker") { materialLinkPickerStore(materialUseCases = useCases.materialUseCases, single = true) },
            taskFiltersStore = taskFiltersStore(),
            taskPickerStore = viewModel(key = "task_picker") {
                taskLinkPickerStore(
                    taskUseCases = useCases.taskUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    single = true
                )
            },
            timePunchFiltersStore = timePunchFiltersStore(),
            timePunchPickerStore = viewModel(key = "time_punch_picker") {
                timePunchLinkPickerStore(
                    timePunchUseCases = useCases.timePunchUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    single = true
                )
            },
            deviceLocationFiltersStore = deviceLocationFiltersStore(),
            deviceLocationPickerStore = viewModel(key = "device_location_picker") {
                deviceLocationLinkPickerStore(
                    deviceLocationUseCases = useCases.deviceLocationUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    single = true
                )
            },
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) },
            accountPickerStore = viewModel(key = "account_picker") { accountLinkPickerStore(userUseCases = useCases.userUseCases, accountUseCases = useCases.accountUseCases, single = true) },
            store = viewModel {
                NfcScreenStore(
                    state = NfcScreenState(),
                    authenticationUseCases = useCases.authenticationUseCases,
                    accountUseCases = useCases.accountUseCases,
                    registeredCodeUseCases = useCases.registeredCodeUseCases
                )
            },
        )
    }
}
