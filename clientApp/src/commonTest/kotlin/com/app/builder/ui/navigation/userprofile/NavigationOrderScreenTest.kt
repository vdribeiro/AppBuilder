package com.app.builder.ui.navigation.userprofile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.storage.AppFile
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.navigation.NavigationOrder
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore

class NavigationOrderScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, home = true, tasks = true) }
        NavigationOrder.reset()
        AppFile.currentUser.save { FakeData.adminUser.uuid.toString() }
    }

    /** Verifies that the order follows the saved navigation order, with the routes it does not name after it in their default order. */
    @Test
    fun orderFollowsTheSavedOrder() = runUnitTest {
        NavigationOrder.set { listOf(NavigationRoute.TASK.name, NavigationRoute.HOME.name) }
        val store = store { NavigationOrderScreenStore(state = NavigationOrderScreenState()) }

        val state = store.stateFlow.first { it.order.first() == NavigationRoute.TASK }

        assertEquals(expected = listOf(NavigationRoute.TASK, NavigationRoute.HOME) + (NavigationRoute.entries - NavigationRoute.TASK - NavigationRoute.HOME), actual = state.order)
    }

    /** Verifies that reordering puts the routes in their new order among the positions they held, leaving every other route in place, and saves it. */
    @Test
    fun reorderMovesOnlyTheReorderedRoutes() = runUnitTest {
        val store = store { NavigationOrderScreenStore(state = NavigationOrderScreenState()) }

        store.send(action = NavigationOrderScreenAction.Reorder(routes = listOf(NavigationRoute.TASK, NavigationRoute.HOME)))

        val expected = NavigationRoute.entries.map {
            when (it) {
                NavigationRoute.HOME -> NavigationRoute.TASK
                NavigationRoute.TASK -> NavigationRoute.HOME
                else -> it
            }
        }
        assertEquals(expected = expected, actual = store.stateFlow.first { it.order.first() == NavigationRoute.TASK }.order)
        assertEquals(expected = expected.map { it.name }, actual = NavigationOrder.value)
        assertEquals(expected = expected.map { it.name }, actual = AppFile.devicePreferences.navigationOrder().first())
    }

    /** Verifies that reordering routes into the order they already hold saves nothing. */
    @Test
    fun reorderIntoTheSameOrderSavesNothing() = runUnitTest {
        val store = store { NavigationOrderScreenStore(state = NavigationOrderScreenState()) }

        store.send(action = NavigationOrderScreenAction.Reorder(routes = listOf(NavigationRoute.HOME, NavigationRoute.TASK)))

        assertEquals(expected = NavigationRoute.entries.toList(), actual = store.state.order.toList())
        assertEquals(expected = emptyList<String>(), actual = AppFile.devicePreferences.navigationOrder().first())
    }

    /**
     * Logs the admin in and renders the navigation order screen.
     *
     * @return The [NavigationOrderScreenStore] rendered.
     */
    private suspend fun ComposeUiTest.setNavigationOrderScreen(): NavigationOrderScreenStore {
        val useCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val store = store { NavigationOrderScreenStore(state = NavigationOrderScreenState()) }
        setUI { NavigationOrderScreen(sessionStore = sessionStore, store = store) }
        return store
    }

    /** Verifies that the screen lists the routes the account can open, and that the reset button restores the default order. */
    @Test
    fun resetButtonRestoresTheDefaultOrder() = runUITest {
        NavigationOrder.set { listOf(NavigationRoute.TASK.name, NavigationRoute.HOME.name) }
        AppFile.devicePreferences.setNavigationOrder(order = listOf(NavigationRoute.TASK.name, NavigationRoute.HOME.name))
        val store = setNavigationOrderScreen()

        waitUntil { store.state.order.first() == NavigationRoute.TASK }
        onNodeWithTag(testTag = NavigationRoute.HOME.text).assertIsDisplayed()
        onNodeWithTag(testTag = NavigationRoute.TASK.text).assertIsDisplayed()
        onNodeWithTag(testTag = NavigationRoute.DESIGN_COLORS.text).assertDoesNotExist()

        onNodeWithTag(testTag = "navigation_order_reset").performClick()

        waitUntil { store.state.order == NavigationRoute.entries }
        assertEquals(expected = emptyList<String>(), actual = NavigationOrder.value)
        assertEquals(expected = emptyList<String>(), actual = AppFile.devicePreferences.navigationOrder().first())
    }
}
