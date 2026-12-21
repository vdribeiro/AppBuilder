package com.app.builder.ui.navigation.equipment

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.domain.equipment.Equipment
import com.app.builder.ui.feature.equipment.EquipmentItem

/** Actions that can be dispatched to an equipment list store. */
sealed interface EquipmentListScreenAction {
    /**
     * Selects an equipment, either navigating to its detail screen or toggling its selection when in delete mode.
     *
     * @param equipmentUuid UUID of the equipment that was selected.
     */
    data class SelectEquipment(val equipmentUuid: String): EquipmentListScreenAction

    /** Requests a equipments sync. */
    data object SyncEquipments: EquipmentListScreenAction
}

/**
 * State of the equipment list, holding the equipments to display and whether batch delete selection is active.
 *
 * @property equipments Equipments currently displayed.
 * @property visibleProperties Equipment properties shown on each row.
 * @property openEquipmentUuid UUID of the equipment whose detail screen is open, or `null` when none is.
 * @property selectedEquipmentUuid UUID of the equipment selected last, kept after its detail screen closes, or `null` when none was selected.
 */
data class EquipmentListScreenState(
    val equipments: ImmutableList<EquipmentItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<Equipment.Property> = persistentSetOf(),
    val openEquipmentUuid: String? = null,
    val selectedEquipmentUuid: String? = null,
)
