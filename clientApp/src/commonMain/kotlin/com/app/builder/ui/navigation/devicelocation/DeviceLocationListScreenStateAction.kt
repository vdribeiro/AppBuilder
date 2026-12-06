package com.app.builder.ui.navigation.devicelocation

import kotlin.uuid.Uuid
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
    /** Records the last known location of this device for the current user. */
    data object RecordDeviceLocation: DeviceLocationListScreenAction
    /** Reports that the location permission was denied. */
    data object LocationPermissionDenied: DeviceLocationListScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: DeviceLocationListScreenAction
}

/**
 * State of the device location list.
 *
 * @property deviceLocations Device locations currently displayed.
 * @property userUuid UUID of the current user, or `null` when no user is signed in.
 * @property message Translation key of the message shown to the user, or `null` when there is nothing to report.
 * @property selectedDeviceLocationUuid UUID of the device location selected or recorded last, kept after its detail screen closes, or `null` when there is none.
 */
data class DeviceLocationListScreenState(
    val deviceLocations: ImmutableList<DeviceLocationItem> = persistentListOf(),
    val userUuid: Uuid? = null,
    val message: String? = null,
    val selectedDeviceLocationUuid: String? = null,
)
