package com.app.builder.ui.feature.material

import androidx.compose.runtime.Immutable
import com.app.builder.domain.material.Material

/**
 * A material as shown by [MaterialList] and [MaterialCard].
 *
 * @property material The material.
 */
@Immutable
data class MaterialItem(
    val material: Material,
)
