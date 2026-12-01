package com.app.builder.ui.navigation.devicelocation

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import com.app.builder.domain.DeviceLocation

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
 * @property deviceLocation Device location being viewed, or `null` while it's still loading.
 * @property userNames Names of the known users by their unique identifier.
 */
data class DeviceLocationDetailScreenState(
    val deviceLocation: DeviceLocation? = null,
    val userNames: ImmutableMap<Uuid, String> = persistentMapOf(),
)
