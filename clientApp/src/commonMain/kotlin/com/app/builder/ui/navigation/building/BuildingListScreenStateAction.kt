package com.app.builder.ui.navigation.building

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.domain.building.Building
import com.app.builder.ui.feature.building.BuildingItem

/** Actions that can be dispatched to a building list store. */
sealed interface BuildingListScreenAction {
    /**
     * Selects a building, either navigating to its detail screen or toggling its selection when in delete mode.
     *
     * @param buildingUuid UUID of the building that was selected.
     */
    data class SelectBuilding(val buildingUuid: String): BuildingListScreenAction

    /** Requests a buildings sync. */
    data object SyncBuildings: BuildingListScreenAction
}

/**
 * State of the building list, holding the buildings to display and whether batch delete selection is active.
 *
 * @property buildings Buildings currently displayed.
 * @property visibleProperties Building properties shown on each row.
 * @property openBuildingUuid UUID of the building whose detail screen is open, or `null` when none is.
 * @property selectedBuildingUuid UUID of the building selected last, kept after its detail screen closes, or `null` when none was selected.
 */
data class BuildingListScreenState(
    val buildings: ImmutableList<BuildingItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<Building.Property> = persistentSetOf(),
    val openBuildingUuid: String? = null,
    val selectedBuildingUuid: String? = null,
)
