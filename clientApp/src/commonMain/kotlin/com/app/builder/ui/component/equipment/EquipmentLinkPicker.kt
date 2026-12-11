package com.app.builder.ui.component.equipment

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
import com.app.builder.domain.Equipment
import com.app.builder.domain.gateway.equipment.EquipmentUseCases
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPicker
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.feature.equipment.EquipmentList
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Creates the store of a equipment picker, picking from every equipment that is not deleted, with the equipment list filters.
 *
 * @param equipmentUseCases Use cases used to observe every equipment.
 * @param single Whether at most one equipment is ticked.
 * @return The equipment picker store.
 */
internal fun equipmentLinkPickerStore(equipmentUseCases: EquipmentUseCases, single: Boolean = false): LinkPickerStore<Equipment, EquipmentItem> = LinkPickerStore(
    state = LinkPickerState(filters = equipmentFilterDefaults),
    candidates = equipmentUseCases.observeEquipments().map { equipments -> equipments.filter { it.deletedAt == null } },
    filters = flow { emitAll(flow = AppFile.EquipmentPreferences.cache().map { it ?: equipmentFilterDefaults }) },
    uuid = { it.uuid },
    single = single,
    toItems = { candidates, filters, _ ->
        candidates.filtered(actionBarData = filters.copy(showDeleted = false)).map { EquipmentItem(equipment = it) }
    }
)

/**
 * A dialog to tick the equipments to link, shown while the picker is open.
 *
 * @param store Provides the equipment picker state and receives its actions.
 * @param filtersStore The equipment list filters.
 * @param title The title of the dialog, translated.
 * @param onConfirm Callback for when the dialog is saved, with the ticked equipments as links.
 */
@Composable
fun EquipmentLinkPicker(
    store: Store<LinkPickerState<Equipment, EquipmentItem>, LinkPickerAction>,
    filtersStore: Store<FiltersState, FiltersAction>,
    title: String = "",
    onConfirm: (ImmutableList<Link>) -> Unit = {},
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val visibleProperties = remember(state.filters.visibleProperties) { state.filters.visibleProperties.toEquipmentProperties() }

    LinkPicker(
        modifier = Modifier.testTag(tag = "equipment_picker"),
        store = store,
        filtersStore = filtersStore,
        title = title,
        onConfirm = { equipments -> onConfirm(equipments.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()) },
    ) { items, onClick ->
        EquipmentList(items = items, visibleProperties = visibleProperties, checkedUuids = state.picked, onClick = { onClick(it.equipment.uuid.toString()) })
    }
}

@PreviewLightDark
@Composable
private fun EquipmentLinkPickerPreview() = Preview {
    InjectTranslations(translations = mapOf("building_link_equipments_title" to "Link equipments"))
    val picked = Equipment(name = "Air Compressor")
    EquipmentLinkPicker(
        store = previewStore(
            initialState = LinkPickerState(
                open = true,
                picked = persistentSetOf(picked.uuid),
                filters = equipmentFilterDefaults,
                items = persistentListOf(EquipmentItem(equipment = picked), EquipmentItem(equipment = Equipment(name = "Freight Elevator"))),
            )
        ),
        filtersStore = previewStore(initialState = FiltersState()),
        title = "building_link_equipments_title",
    )
}
