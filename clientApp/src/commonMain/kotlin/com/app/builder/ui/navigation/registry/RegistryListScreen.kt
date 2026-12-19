package com.app.builder.ui.navigation.registry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.config.ClientFlags
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.registry.RegistryList
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Registry List Screen, showing the list of registries and requesting a registries sync each time it is shown.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The registry filters shared by every registry screen.
 * @param store Provides the registry list state and receives its actions.
 */
@Composable
fun RegistryListScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    store: Store<RegistryListScreenState, RegistryListScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    LaunchedEffect(Unit) { store.send(action = RegistryListScreenAction.SyncRegistries) }

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                onReportClick = if (flags.registryReports) {
                    { router.navigate(screen = Screen.RegistryReport, option = Router.NavOption.REPLACE_LAST) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.REGISTRY) },
    ) {
        RegistryList(
            items = state.registries,
            visibleProperties = state.visibleProperties,
            selectedUuid = state.openRegistryUuid,
            scrollToUuid = state.selectedRegistryUuid,
            onClick = { store.send(action = RegistryListScreenAction.SelectRegistry(registryUuid = it.registry.requestUuid.toString())) }
        )
    }
}

@PreviewLightDark
@Composable
private fun RegistryListScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "navigation_registry" to "Registry"
        )
    )
    RegistryListScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        store = previewStore(initialState = RegistryListScreenState())
    )
}
