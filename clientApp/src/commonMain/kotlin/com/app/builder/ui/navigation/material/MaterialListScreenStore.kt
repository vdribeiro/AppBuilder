package com.app.builder.ui.navigation.material

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import androidx.compose.runtime.snapshotFlow
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.buildingmaterial.BuildingMaterialUseCases
import com.app.builder.domain.gateway.material.MaterialUseCases
import com.app.builder.ui.feature.material.MaterialItem
import com.app.builder.ui.feature.material.filtered
import com.app.builder.ui.feature.material.toMaterialProperties
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the material list, combining materials with the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial material list state.
 * @property router The router used for navigation.
 * @property materialUseCases Use cases used to observe and delete materials.
 * @property buildingMaterialUseCases Use cases used to sync the links between buildings and materials.
 */
class MaterialListScreenStore(
    state: MaterialListScreenState,
    private val router: Router,
    private val materialUseCases: MaterialUseCases,
    private val buildingMaterialUseCases: BuildingMaterialUseCases
): Store<MaterialListScreenState, MaterialListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: MaterialListScreenState, action: MaterialListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is MaterialListScreenAction.SelectMaterial -> selectMaterial(action = action)
            MaterialListScreenAction.SyncMaterials -> syncMaterials()
        }
    }

    /**
     * Observes materials and keeps the displayed list in sync.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val materialsFlow = materialUseCases.observeMaterials().toStateFlow(initialValue = emptyList())
        val actionBarDataFlow = AppFile.materialPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow { (router.backStack.lastOrNull { it is Screen.MaterialDetail } as? Screen.MaterialDetail)?.uuid }
            .distinctUntilChanged()
        launch(id = "selectedMaterial") {
            selectedUuidFlow.collect { uuid -> updateState { it.copy(openMaterialUuid = uuid, selectedMaterialUuid = uuid ?: it.selectedMaterialUuid) } }
        }

        combine(
            flow = materialsFlow,
            flow2 = actionBarDataFlow,
        ) { materials, actionBarData ->
            materials to actionBarData
        }.mapLatest { [materials, actionBarData] ->
            materials.filtered(actionBarData = actionBarData).map { MaterialItem(material = it) }.toPersistentList() to actionBarData.visibleProperties.toMaterialProperties()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterMaterials") { [materials, visibleProperties] ->
                updateState { it.copy(materials = materials, visibleProperties = visibleProperties) }
                AppFile.materialPreferences.saveCount(count = materials.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Navigates to the detail screen of the selected material.
     *
     * @param action Action carrying the UUID of the selected material.
     * @return The [Job] representing this execution.
     */
    private fun selectMaterial(action: MaterialListScreenAction.SelectMaterial): Job = launch(id = "selectMaterial") {
        router.navigate(screen = Screen.MaterialDetail(uuid = action.materialUuid), option = Router.NavOption.REPLACE_LAST)
    }

    /**
     * Requests a sync of the materials and their links, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun syncMaterials(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "syncMaterials") {
            materialUseCases.syncMaterials()
            buildingMaterialUseCases.syncBuildingMaterials()
        }
    }

    companion object {
        private const val TAG = "MaterialListScreenStore"
    }
}