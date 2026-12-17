package com.app.builder.ui.feature.building

import androidx.compose.runtime.Immutable
import com.app.builder.domain.building.Building

/**
 * A building as shown by [BuildingList] and [BuildingCard].
 *
 * @property building The building.
 * @property latitude The latitude as typed, shown by [BuildingCard], empty when there is none.
 * @property longitude The longitude as typed, shown by [BuildingCard], empty when there is none.
 * @property latitudeError Whether [latitude] is invalid.
 * @property longitudeError Whether [longitude] is invalid.
 */
@Immutable
data class BuildingItem(
    val building: Building,
    val latitude: String = "",
    val longitude: String = "",
    val latitudeError: Boolean = false,
    val longitudeError: Boolean = false,
)
