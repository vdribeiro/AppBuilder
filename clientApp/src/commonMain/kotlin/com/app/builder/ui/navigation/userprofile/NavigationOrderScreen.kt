package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.toImmutableList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.fullPermissions
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.navigation.NavigationSection
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.user.NavigationOrderGroup
import com.app.builder.ui.feature.user.NavigationOrderItem
import com.app.builder.ui.feature.user.NavigationOrderSettings
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Navigation Order Screen: the routes the current account can open, grouped by [NavigationSection], each dragged to a new place within its group.
 *
 * @param sessionStore The store holding the current user's account, whose permissions decide the routes.
 * @param store Provides the navigation order screen state and receives its actions.
 */
@Composable
fun NavigationOrderScreen(
    sessionStore: Store<SessionState, Unit>,
    store: Store<NavigationOrderScreenState, NavigationOrderScreenAction>,
) {
    val session by sessionStore.stateFlow.collectAsStateWithLifecycle()
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()

    val router = LocalRouter.current
    val sections = remember(key1 = session.account, key2 = flags, key3 = state.order) {
        NavigationSection.entries.associateWith { section ->
            state.order.filter { it.section == section && it.permits(account = session.account, flags = flags) }
        }.filterValues { it.isNotEmpty() }
    }

    Screen(
        onBackClick = { router.back() },
        topBar = {
            TopActionBar(
                title = "navigation_order_title",
                onBackClick = { router.back() }
            )
        },
    ) {
        NavigationOrderSettings(
            groups = sections.map { [section, routes] ->
                NavigationOrderGroup(
                    title = section.titleKey,
                    items = routes.map { NavigationOrderItem(name = it.text, icon = it.icon) }.toImmutableList(),
                )
            }.toImmutableList(),
            onReorder = { names ->
                val routes = names.mapNotNull { name -> state.order.firstOrNull { it.text == name } }
                store.send(action = NavigationOrderScreenAction.Reorder(routes = routes))
            },
            onResetClick = { store.send(action = NavigationOrderScreenAction.Reset) },
        )
    }
}

/** The translation key of the section's title. */
private val NavigationSection.titleKey: String
    get() = when (this) {
        NavigationSection.MAIN -> "navigation_app"
        NavigationSection.SYSTEM -> "navigation_system"
        NavigationSection.DESIGN -> "navigation_design"
    }

@PreviewLightDark
@Composable
private fun NavigationOrderScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "navigation_order_title" to "Navigation Order",
            "navigation_app" to "App",
            "navigation_home" to "Home",
            "navigation_order_reset" to "Restore Default Order",
        )
    )
    NavigationOrderScreen(
        sessionStore = previewStore(initialState = SessionState(loaded = true, account = Account(username = "preview", permissions = fullPermissions))),
        store = previewStore(initialState = NavigationOrderScreenState()),
    )
}
