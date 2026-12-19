package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.ui.component.navigation.NavigationRoute

/** Actions supported by the Navigation Order Screen. */
sealed interface NavigationOrderScreenAction {
    /**
     * Swaps the positions of two routes.
     *
     * @param route The route moved.
     * @param target The route taking the place of [route].
     */
    data class Move(val route: NavigationRoute, val target: NavigationRoute): NavigationOrderScreenAction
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
