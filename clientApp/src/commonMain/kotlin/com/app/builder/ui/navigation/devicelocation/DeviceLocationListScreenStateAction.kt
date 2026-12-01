package com.app.builder.ui.navigation.devicelocation

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.core.devicelocation.DeviceLocation
import com.app.builder.ui.component.list.DeviceLocationItem

/** Actions that can be dispatched to a device location list store. */
sealed interface DeviceLocationListScreenAction {
    /**
     * Selects a device location, navigating to its detail screen.
     *
     * @param deviceLocationUuid UUID of the device location that was selected.
     */
    data class SelectDeviceLocation(val deviceLocationUuid: String): DeviceLocationListScreenAction
    /**
     * Records the location of this device for the current user.
     *
     * @param deviceLocation The location fix of this device.
     */
    data class RecordDeviceLocation(val deviceLocation: DeviceLocation): DeviceLocationListScreenAction
}

/**
 * State of the device location list.
 *
 * @property deviceLocations Device locations currently displayed.
 * @property userUuid UUID of the current user, or `null` when no user is signed in.
 */
data class DeviceLocationListScreenState(
    val deviceLocations: ImmutableList<DeviceLocationItem> = persistentListOf(),
    val userUuid: Uuid? = null,
)
