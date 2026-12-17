package com.app.builder.ui.feature.devicelocation

import kotlin.math.round
import androidx.compose.runtime.Immutable
import com.app.builder.domain.devicelocation.DeviceLocation

/**
 * A device location as shown by [DeviceLocationList] and [DeviceLocationCard].
 *
 * @property deviceLocation The device location.
 * @property userName The name of the user of the device, or `null` when it is unknown.
 */
@Immutable
data class DeviceLocationItem(
    val deviceLocation: DeviceLocation,
    val userName: String? = null,
)

/**
 * Rounds this value to one decimal place.
 *
 * @return This value rounded to one decimal place, as text.
 */
internal fun Double.rounded(): String = (round(x = this * 10.0) / 10.0).toString()
