package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.ui.component.navigation.NavigationOrder
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.navigation.ordered
import com.app.builder.ui.store.Store

/**
 * Store backing the Navigation Order Screen, saving each change to the current user's navigation order on this device.
 *
 * @param state The initial [NavigationOrderScreenState].
 */
class NavigationOrderScreenStore(
    state: NavigationOrderScreenState,
): Store<NavigationOrderScreenState, NavigationOrderScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: NavigationOrderScreenState, action: NavigationOrderScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is NavigationOrderScreenAction.Move -> move(state = state, action = action)
            NavigationOrderScreenAction.Reset -> save(order = emptyList())
        }
    }

    /**
     * Observes the navigation order of the current user.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        NavigationOrder.flow.observe(id = "order") { order ->
            updateState { it.copy(order = NavigationRoute.entries.ordered(order = order).toPersistentList()) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Swaps the positions of the action's routes in the [state]'s order and saves it.
     *
     * @param state The state the action was sent in.
     * @param action The action holding the routes.
     */
    private fun move(state: NavigationOrderScreenState, action: NavigationOrderScreenAction.Move) {
        val from = state.order.indexOf(element = action.route)
        val to = state.order.indexOf(element = action.target)
        if (from < 0 || to < 0) return
        val order = state.order.toMutableList().apply {
            set(index = from, element = action.target)
            set(index = to, element = action.route)
        }
        save(order = order.map { it.name })
    }

    /**
     * Sets the navigation order of the current user and saves it, the default order when [order] is empty.
     *
     * @param order The route names, in display order.
     * @return The [Job] representing this execution.
     */
    private fun save(order: List<String>): Job = launch(id = "save") {
        Telemetry.info(tag = TAG, message = "Save navigation order $order")

        if (!AppFile.navigationOrder.set(order = order)) {
            return@launch Telemetry.error(tag = TAG, message = "Unable to save navigation order $order")
        }
        NavigationOrder.set { order }
    }

    companion object {
        private const val TAG = "NavigationOrderScreenStore"
    }
}
