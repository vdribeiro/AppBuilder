package com.app.builder.ui.navigation.registry

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.platform.OS
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.domain.registry.Registry
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.registry.RegistryCard
import com.app.builder.ui.feature.registry.RegistryItem
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Registry Detail Screen, showing a single registry.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The registry filters, shown when the registry list is beside this screen.
 * @param store Provides the registry detail state.
 */
@Composable
fun RegistryDetailScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    store: Store<RegistryDetailScreenState, Unit>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()
    val router = LocalRouter.current
    val splitScreen = LocalSplitScreen.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore.takeIf { splitScreen },
                onReportClick = if (splitScreen && flags.registryReports) {
                    { router.navigate(screen = Screen.RegistryReport, option = Router.NavOption.REPLACE_LAST) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.REGISTRY) },
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(state = rememberScrollState())) {
            RegistryCard(item = state.item)
        }
    }
}

@PreviewLightDark
@Composable
private fun RegistryDetailScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "registry_request_type" to "Action",
            "registry_entity_type" to "Entity Type",
        )
    )
    val registry = Registry(
        requestUuid = uuid(),
        requestType = "POST",
        requestUtc = now(),
        requestSentUtc = now(),
        userUuid = uuid(),
        appVersion = "1.0.0",
        os = OS.Android,
        osVersion = "16",
        brand = "Google",
        model = "Pixel",
        deviceUuid = uuid(),
        entityUuid = uuid(),
        entityType = EntityType.TASK,
        payload = null
    )
    RegistryDetailScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        store = previewStore(initialState = RegistryDetailScreenState(item = RegistryItem(registry = registry)))
    )
}
