package com.app.builder.ui.navigation.devicelocation

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.ui.feature.devicelocation.DeviceLocationItem

/** Actions that can be dispatched to a device location list store. */
sealed interface DeviceLocationListScreenAction {
    /**
     * Selects a device location, navigating to its detail screen.
     *
     * @param deviceLocationUuid UUID of the device location that was selected.
     */
    data class SelectDeviceLocation(val deviceLocationUuid: String): DeviceLocationListScreenAction
    /** Records the last known location of this device for the current user. */
    data object Punch: DeviceLocationListScreenAction
    /** Reports that the location permission was denied. */
    data object LocationPermissionDenied: DeviceLocationListScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: DeviceLocationListScreenAction

    /** Requests a device locations sync. */
    data object SyncDeviceLocations: DeviceLocationListScreenAction
}

/**
 * State of the device location list.
 *
 * @property deviceLocations Device locations currently displayed.
 * @property visibleProperties Device location properties shown on each row.
 * @property userUuid UUID of the current user, or `null` when no user is signed in.
 * @property recordable Whether the current user can create a device location for itself.
 * @property message Translation key of the message shown to the user, or `null` when there is nothing to report.
 * @property openDeviceLocationUuid UUID of the device location whose detail screen is open, or `null` when none is.
 * @property selectedDeviceLocationUuid UUID of the device location selected or recorded last, kept after its detail screen closes, or `null` when there is none.
 */
data class DeviceLocationListScreenState(
    val deviceLocations: ImmutableList<DeviceLocationItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<DeviceLocation.Property> = persistentSetOf(),
    val userUuid: Uuid? = null,
    val recordable: Boolean = false,
    val message: String? = null,
    val openDeviceLocationUuid: String? = null,
    val selectedDeviceLocationUuid: String? = null,
)
