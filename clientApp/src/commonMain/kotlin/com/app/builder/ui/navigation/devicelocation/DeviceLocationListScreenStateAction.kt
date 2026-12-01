package com.app.builder.ui.navigation.devicelocation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.ui.component.list.DeviceLocationItem

/** Actions that can be dispatched to a device location list store. */
sealed interface DeviceLocationListScreenAction {
    /**
     * Selects a device location, navigating to its detail screen.
     *
     * @param deviceLocationUuid UUID of the device location that was selected.
     */
    data class SelectDeviceLocation(val deviceLocationUuid: String): DeviceLocationListScreenAction
}

/**
 * State of the device location list.
 *
 * @property deviceLocations Device locations currently displayed.
 */
data class DeviceLocationListScreenState(
    val deviceLocations: ImmutableList<DeviceLocationItem> = persistentListOf(),
)
