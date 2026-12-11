package com.app.builder.ui.component.material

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
import com.app.builder.domain.Material
import com.app.builder.domain.gateway.material.MaterialUseCases
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPicker
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.feature.material.MaterialItem
import com.app.builder.ui.feature.material.MaterialList
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Creates the store of a material picker, picking from every material that is not deleted, with the material list filters.
 *
 * @param materialUseCases Use cases used to observe every material.
 * @param single Whether at most one material is ticked.
 * @return The material picker store.
 */
internal fun materialLinkPickerStore(materialUseCases: MaterialUseCases, single: Boolean = false): LinkPickerStore<Material, MaterialItem> = LinkPickerStore(
    state = LinkPickerState(filters = materialFilterDefaults),
    candidates = materialUseCases.observeMaterials().map { materials -> materials.filter { it.deletedAt == null } },
    filters = flow { emitAll(flow = AppFile.MaterialPreferences.cache().map { it ?: materialFilterDefaults }) },
    uuid = { it.uuid },
    single = single,
    toItems = { candidates, filters, _ ->
        candidates.filtered(actionBarData = filters.copy(showDeleted = false)).map { MaterialItem(material = it) }
    }
)

/**
 * A dialog to tick the materials to link, shown while the picker is open.
 *
 * @param store Provides the material picker state and receives its actions.
 * @param filtersStore The material list filters.
 * @param title The title of the dialog, translated.
 * @param onConfirm Callback for when the dialog is saved, with the ticked materials as links.
 */
@Composable
fun MaterialLinkPicker(
    store: Store<LinkPickerState<Material, MaterialItem>, LinkPickerAction>,
    filtersStore: Store<FiltersState, FiltersAction>,
    title: String = "",
    onConfirm: (ImmutableList<Link>) -> Unit = {},
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val visibleProperties = remember(state.filters.visibleProperties) { state.filters.visibleProperties.toMaterialProperties() }

    LinkPicker(
        modifier = Modifier.testTag(tag = "material_picker"),
        store = store,
        filtersStore = filtersStore,
        title = title,
        onConfirm = { materials -> onConfirm(materials.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()) },
    ) { items, onClick ->
        MaterialList(items = items, visibleProperties = visibleProperties, checkedUuids = state.picked, onClick = { onClick(it.material.uuid.toString()) })
    }
}

@PreviewLightDark
@Composable
private fun MaterialLinkPickerPreview() = Preview {
    InjectTranslations(translations = mapOf("building_link_materials_title" to "Link materials"))
    val picked = Material(name = "Copper Cable")
    MaterialLinkPicker(
        store = previewStore(
            initialState = LinkPickerState(
                open = true,
                picked = persistentSetOf(picked.uuid),
                filters = materialFilterDefaults,
                items = persistentListOf(MaterialItem(material = picked), MaterialItem(material = Material(name = "Cement"))),
            )
        ),
        filtersStore = previewStore(initialState = FiltersState()),
        title = "building_link_materials_title",
    )
}
