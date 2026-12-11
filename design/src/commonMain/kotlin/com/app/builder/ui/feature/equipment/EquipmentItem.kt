package com.app.builder.ui.feature.equipment

import androidx.compose.runtime.Immutable
import com.app.builder.domain.Equipment

/**
 * An equipment as shown by [EquipmentList] and [EquipmentCard].
 *
 * @property equipment The equipment.
 */
@Immutable
data class EquipmentItem(
    val equipment: Equipment,
)
