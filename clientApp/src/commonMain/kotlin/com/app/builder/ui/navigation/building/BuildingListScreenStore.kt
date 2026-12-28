package com.app.builder.ui.navigation.building

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import androidx.compose.runtime.snapshotFlow
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.building.BuildingUseCases
import com.app.builder.domain.gateway.buildingequipment.BuildingEquipmentUseCases
import com.app.builder.domain.gateway.buildingmaterial.BuildingMaterialUseCases
import com.app.builder.domain.gateway.buildinguser.BuildingUserUseCases
import com.app.builder.ui.feature.building.BuildingItem
import com.app.builder.ui.feature.building.filtered
import com.app.builder.ui.feature.building.toBuildingProperties
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the building list, combining buildings with the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial building list state.
 * @property router The router used for navigation.
 * @property buildingUseCases Use cases used to observe and delete buildings.
 * @property buildingEquipmentUseCases Use cases used to sync the links between buildings and equipments.
 * @property buildingMaterialUseCases Use cases used to sync the links between buildings and materials.
 * @property buildingUserUseCases Use cases used to sync the links between buildings and users, and to observe the buildings of the current user.
 * @property authenticationUseCases Use cases used to observe the current user.
 */
class BuildingListScreenStore(
    state: BuildingListScreenState,
    private val router: Router,
    private val buildingUseCases: BuildingUseCases,
    private val buildingEquipmentUseCases: BuildingEquipmentUseCases,
    private val buildingMaterialUseCases: BuildingMaterialUseCases,
    private val buildingUserUseCases: BuildingUserUseCases,
    private val authenticationUseCases: AuthenticationUseCases
): Store<BuildingListScreenState, BuildingListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: BuildingListScreenState, action: BuildingListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is BuildingListScreenAction.SelectBuilding -> selectBuilding(action = action)
            BuildingListScreenAction.SyncBuildings -> syncBuildings()
        }
    }

    /**
     * Observes buildings and the buildings of the current user, and keeps the displayed list in sync.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val buildingsFlow = buildingUseCases.observeBuildings().toStateFlow(initialValue = emptyList())
        val mineUuidsFlow = authenticationUseCases.observeCurrentUser()
            .flatMapLatest { user -> user?.let { buildingUserUseCases.observeBuildingsOfUser(userUuid = it.uuid) } ?: flowOf(value = emptyList()) }
            .map { buildings -> buildings.map { it.uuid }.toSet() }
        val actionBarDataFlow = AppFile.buildingPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow { (router.backStack.lastOrNull { it is Screen.BuildingDetail } as? Screen.BuildingDetail)?.uuid }
            .distinctUntilChanged()
        launch(id = "selectedBuilding") {
            selectedUuidFlow.collect { uuid -> updateState { it.copy(openBuildingUuid = uuid, selectedBuildingUuid = uuid ?: it.selectedBuildingUuid) } }
        }

        combine(
            flow = buildingsFlow,
            flow2 = actionBarDataFlow,
            flow3 = mineUuidsFlow,
        ) { buildings, actionBarData, mineUuids ->
            Triple(first = buildings, second = actionBarData, third = mineUuids)
        }.mapLatest { [buildings, actionBarData, mineUuids] ->
            buildings.filtered(actionBarData = actionBarData, mineUuids = mineUuids).map { BuildingItem(building = it) }.toPersistentList() to actionBarData.visibleProperties.toBuildingProperties()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterBuildings") { [buildings, visibleProperties] ->
                updateState { it.copy(buildings = buildings, visibleProperties = visibleProperties) }
                AppFile.buildingPreferences.saveCount(count = buildings.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Navigates to the detail screen of the selected building.
     *
     * @param action Action carrying the UUID of the selected building.
     * @return The [Job] representing this execution.
     */
    private fun selectBuilding(action: BuildingListScreenAction.SelectBuilding): Job = launch(id = "selectBuilding") {
        router.navigate(screen = Screen.BuildingDetail(uuid = action.buildingUuid), option = Router.NavOption.REPLACE_LAST)
    }

    /**
     * Requests a sync of the buildings and their links, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun syncBuildings(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "syncBuildings") {
            buildingUseCases.syncBuildings()
            buildingEquipmentUseCases.syncBuildingEquipments()
            buildingMaterialUseCases.syncBuildingMaterials()
            buildingUserUseCases.syncBuildingUsers()
        }
    }

    companion object {
        private const val TAG = "BuildingListScreenStore"
    }
}