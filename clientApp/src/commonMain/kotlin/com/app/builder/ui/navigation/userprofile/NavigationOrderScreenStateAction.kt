package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.ui.component.navigation.NavigationRoute

/** Actions supported by the Navigation Order Screen. */
sealed interface NavigationOrderScreenAction {
    /**
     * Puts routes in a new order among the positions they hold, leaving every other route in place.
     *
     * @param routes The routes, in their new order.
     */
    data class Reorder(val routes: List<NavigationRoute>): NavigationOrderScreenAction
    /** Restores the default order of the routes. */
    object Reset: NavigationOrderScreenAction
}

/**
 * State of the Navigation Order Screen.
 *
 * @property order Every route, in the order of the current user.
 */
data class NavigationOrderScreenState(
    val order: ImmutableList<NavigationRoute> = NavigationRoute.entries.toPersistentList(),
)
