package com.app.builder.ui.navigation.material

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.domain.material.Material
import com.app.builder.ui.feature.material.MaterialItem

/** Actions that can be dispatched to a material list store. */
sealed interface MaterialListScreenAction {
    /**
     * Selects a material, either navigating to its detail screen or toggling its selection when in delete mode.
     *
     * @param materialUuid UUID of the material that was selected.
     */
    data class SelectMaterial(val materialUuid: String): MaterialListScreenAction

    /** Requests a materials sync. */
    data object SyncMaterials: MaterialListScreenAction
}

/**
 * State of the material list, holding the materials to display and whether batch delete selection is active.
 *
 * @property materials Materials currently displayed.
 * @property visibleProperties Material properties shown on each row.
 * @property openMaterialUuid UUID of the material whose detail screen is open, or `null` when none is.
 * @property selectedMaterialUuid UUID of the material selected last, kept after its detail screen closes, or `null` when none was selected.
 */
data class MaterialListScreenState(
    val materials: ImmutableList<MaterialItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<Material.Property> = persistentSetOf(),
    val openMaterialUuid: String? = null,
    val selectedMaterialUuid: String? = null,
)
