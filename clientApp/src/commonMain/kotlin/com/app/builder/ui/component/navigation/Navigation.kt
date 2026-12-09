package com.app.builder.ui.component.navigation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.Account
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.ui.Preview
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.core.navigation.NavigationBar
import com.app.builder.ui.core.navigation.NavigationItem
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Renders the app's navigation bar from the routes the current account can open, or nothing while there is no account.
 * The bar shows the [NavigationSection] of the [selected] route. The main section holds the app's domain features plus an item entering each other section,
 * and every other section holds its own routes plus an app item returning to the main section.
 *
 * @param sessionStore The store holding the current user's account, whose permissions decide the routes.
 * @param selected The route of the screen showing the bar, or null if it has none.
 */
@Composable
fun Navigation(
    sessionStore: Store<SessionState, Unit>,
    selected: NavigationRoute? = null,
) {
    val session by sessionStore.stateFlow.collectAsStateWithLifecycle()
    val router = LocalRouter.current
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()
    val routes = remember(key1 = session.account, key2 = flags) {
        NavigationRoute.entries.filter { it.permits(account = session.account, flags = flags) }.toPersistentList()
    }
    val items = remember(key1 = router, key2 = routes, key3 = selected) {
        navigationItems(router = router, routes = routes, selected = selected)
    }
    if (items.isEmpty()) return
    NavigationBar(
        modifier = Modifier
            .testTag(tag = "navigation_bar")
            .fillMaxWidth(),
        scrollable = true,
        items = items.map { it.copy(text = getTranslation(key = it.text)) }.toPersistentList()
    )
}

/**
 * Builds the items of the section the [selected] route belongs to.
 *
 * @param router The router used for navigation.
 * @param routes The routes the current user can open.
 * @param selected The route of the screen showing the bar, or null if it has none.
 * @return The items to display, with their texts as translation keys.
 */
private fun navigationItems(
    router: Router,
    routes: List<NavigationRoute>,
    selected: NavigationRoute?,
): ImmutableList<NavigationItem> {
    if (routes.isEmpty()) return persistentListOf()
    val section = selected?.section ?: NavigationSection.MAIN

    fun NavigationRoute.toItem() = NavigationItem(
        selected = this == selected,
        text = text,
        icon = icon,
        onClick = { router.navigate(screen = screen, option = Router.NavOption.CLEAR) },
    )

    /** An item entering the given section through its first route, if the user can open any. */
    fun MutableList<NavigationItem>.addSectionEntry(section: NavigationSection, text: String, icon: ImageVector) {
        val first = routes.firstOrNull { it.section == section } ?: return
        add(
            NavigationItem(
                text = text,
                icon = icon,
                onClick = { router.navigate(screen = first.screen, option = Router.NavOption.CLEAR) },
            )
        )
    }

    return buildList {
        when (section) {
            NavigationSection.MAIN -> {
                routes.filter { it.section == NavigationSection.MAIN }.forEach { add(it.toItem()) }
                addSectionEntry(section = NavigationSection.SYSTEM, text = "navigation_system", icon = Icons.Filled.Tune)
                addSectionEntry(section = NavigationSection.DESIGN, text = "navigation_design", icon = Icons.Filled.Palette)
            }

            NavigationSection.SYSTEM,
            NavigationSection.DESIGN -> {
                add(
                    NavigationItem(
                        text = "navigation_app",
                        icon = Icons.Filled.Apps,
                        onClick = { router.navigate(screen = authenticatedScreen, option = Router.NavOption.CLEAR) },
                    )
                )
                routes.filter { it.section == section }.forEach { add(it.toItem()) }
            }
        }
    }.toPersistentList()
}

@PreviewLightDark
@Composable
private fun NavigationPreview() = Preview {
    val account = Account(
        username = "preview",
        permissions = PermissionType.entries.associateWith { Permission.WRITE },
    )
    Navigation(sessionStore = previewStore(initialState = SessionState(loaded = true, account = account)), selected = NavigationRoute.TASK)
}
