package com.app.builder.ui.navigation.user

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.building.buildingFiltersStore
import com.app.builder.ui.feature.building.buildingLinkPickerStore
import com.app.builder.ui.feature.equipment.equipmentFiltersStore
import com.app.builder.ui.feature.equipment.equipmentLinkPickerStore
import com.app.builder.ui.feature.user.userFiltersStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.account.AccountScreen
import com.app.builder.ui.navigation.account.AccountScreenState
import com.app.builder.ui.navigation.account.AccountScreenStore
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The user routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.userProvider(useCases: UseCases) {
    entry<Screen.UserList>(metadata = list(group = "user")) {
        val router = LocalRouter.current
        UserListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = userFiltersStore(),
            store = viewModel {
                UserListScreenStore(
                    router = router,
                    state = UserListScreenState(),
                    userUseCases = useCases.userUseCases,
                    accountUseCases = useCases.accountUseCases,
                    roleUseCases = useCases.roleUseCases,
                    buildingUserUseCases = useCases.buildingUserUseCases,
                    equipmentUserUseCases = useCases.equipmentUserUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
        )
    }
    entry<Screen.UserDetail>(metadata = detail(group = "user")) {
        val router = LocalRouter.current
        UserDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = userFiltersStore(),
            buildingFiltersStore = buildingFiltersStore(),
            buildingPickerStore = viewModel(key = "building_picker") { buildingLinkPickerStore(buildingUseCases = useCases.buildingUseCases) },
            equipmentFiltersStore = equipmentFiltersStore(),
            equipmentPickerStore = viewModel(key = "equipment_picker") { equipmentLinkPickerStore(equipmentUseCases = useCases.equipmentUseCases) },
            store = viewModel {
                UserDetailScreenStore(
                    state = UserDetailScreenState(),
                    router = router,
                    userUseCases = useCases.userUseCases,
                    accountUseCases = useCases.accountUseCases,
                    roleUseCases = useCases.roleUseCases,
                    buildingUserUseCases = useCases.buildingUserUseCases,
                    equipmentUserUseCases = useCases.equipmentUserUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    userUuid = it.uuid,
                    new = it.new
                )
            }
        )
    }
    entry<Screen.Account>(metadata = detail(group = "user")) {
        AccountScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            store = viewModel {
                AccountScreenStore(
                    state = AccountScreenState(),
                    userUseCases = useCases.userUseCases,
                    accountUseCases = useCases.accountUseCases,
                    roleUseCases = useCases.roleUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    userUuid = it.uuid
                )
            }
        )
    }
}
