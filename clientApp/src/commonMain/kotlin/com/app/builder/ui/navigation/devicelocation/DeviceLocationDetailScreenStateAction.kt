package com.app.builder.ui.navigation.devicelocation

import com.app.builder.ui.feature.devicelocation.DeviceLocationItem

/** Actions supported by the Device Location Detail Screen. */
sealed interface DeviceLocationDetailScreenAction {
    /** Delete the current device location. */
    data object Delete: DeviceLocationDetailScreenAction
    /** Restore the current deleted device location. */
    data object Restore: DeviceLocationDetailScreenAction
}

/**
 * State of the Device Location Detail Screen.
 *
 * @property item Device location being viewed, or `null` while it's still loading.
 */
data class DeviceLocationDetailScreenState(
    val item: DeviceLocationItem? = null,
)
