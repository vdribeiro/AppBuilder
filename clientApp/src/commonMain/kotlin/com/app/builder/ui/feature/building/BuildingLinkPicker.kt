package com.app.builder.ui.feature.building

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.building.Building
import com.app.builder.domain.gateway.building.BuildingUseCases
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPicker
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Creates the store of a building picker, picking from every building that is not deleted, with the building list filters.
 *
 * @param buildingUseCases Use cases used to observe every building.
 * @param single Whether at most one building is ticked.
 * @return The building picker store.
 */
internal fun buildingLinkPickerStore(buildingUseCases: BuildingUseCases, single: Boolean = false, linkable: Boolean = false): LinkPickerStore<Building, BuildingItem> = LinkPickerStore(
    state = LinkPickerState(filters = buildingFilterDefaults),
    candidates = (if (linkable) buildingUseCases.observeLinkableBuildings() else buildingUseCases.observeBuildings()).map { buildings -> buildings.filter { it.deletedAt == null } },
    filters = flow { emitAll(flow = AppFile.buildingPreferences.cache().map { it ?: buildingFilterDefaults }) },
    uuid = { it.uuid },
    single = single,
    toItems = { candidates, filters, _ ->
        candidates.filtered(actionBarData = filters.copy(showMine = false, showDeleted = false)).map { BuildingItem(building = it) }
    }
)

/**
 * A dialog to tick the buildings to link, shown while the picker is open.
 *
 * @param store Provides the building picker state and receives its actions.
 * @param filtersStore The building list filters.
 * @param title The title of the dialog, translated.
 * @param onConfirm Callback for when the dialog is saved, with the ticked buildings as links.
 */
@Composable
fun BuildingLinkPicker(
    store: Store<LinkPickerState<Building, BuildingItem>, LinkPickerAction>,
    filtersStore: Store<FiltersState, FiltersAction>,
    title: String = "",
    onConfirm: (ImmutableList<Link>) -> Unit = {},
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val visibleProperties = remember(state.filters.visibleProperties) { state.filters.visibleProperties.toBuildingProperties() }

    LinkPicker(
        modifier = Modifier.testTag(tag = "building_picker"),
        store = store,
        filtersStore = filtersStore,
        title = title,
        onConfirm = { buildings -> onConfirm(buildings.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()) },
    ) { items, onClick ->
        BuildingList(items = items, visibleProperties = visibleProperties, checkedUuids = state.picked, onClick = { onClick(it.building.uuid.toString()) })
    }
}

@PreviewLightDark
@Composable
private fun BuildingLinkPickerPreview() = Preview {
    InjectTranslations(translations = mapOf("equipment_link_buildings_title" to "Link buildings"))
    val picked = Building(name = "Headquarters")
    BuildingLinkPicker(
        store = previewStore(
            initialState = LinkPickerState(
                open = true,
                picked = persistentSetOf(picked.uuid),
                filters = buildingFilterDefaults,
                items = persistentListOf(BuildingItem(building = picked), BuildingItem(building = Building(name = "Warehouse"))),
            )
        ),
        filtersStore = previewStore(initialState = FiltersState()),
        title = "equipment_link_buildings_title",
    )
}
