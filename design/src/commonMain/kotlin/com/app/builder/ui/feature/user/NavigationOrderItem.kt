package com.app.builder.ui.feature.user

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * A route row of the [NavigationOrderSettings].
 *
 * @property name The translation key of the route's name, also the test tag of its row.
 * @property icon The icon of the route.
 */
@Immutable
data class NavigationOrderItem(
    val name: String,
    val icon: ImageVector,
)
