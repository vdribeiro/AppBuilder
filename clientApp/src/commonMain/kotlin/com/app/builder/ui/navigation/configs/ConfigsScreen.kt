package com.app.builder.ui.navigation.configs

import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.navigation.Tab
import com.app.builder.ui.core.navigation.Tabs
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.config.ConfigGroups
import com.app.builder.ui.feature.config.ConfigItem
import com.app.builder.ui.feature.config.ConfigValue
import com.app.builder.ui.getTranslation
import com.app.builder.ui.getTranslationState
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Config Screen, showing one section of the flags and configs the current user may read at a time.
 * A row of tabs chooses between the client and the server, and a row below it between the flags and the configs; a tab whose section the user may not read is disabled.
 * Below the tabs, a search field filters the entries by name and description, and the entries are grouped by topic under headers that expand and collapse them.
 *
 * @param sessionStore The session store shared by every screen.
 * @param store The store driving the config sections displayed in the screen.
 */
@Composable
fun ConfigsScreen(
    sessionStore: Store<SessionState, Unit>,
    store: Store<ConfigsScreenState, ConfigsScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    LaunchedEffect(Unit) { store.send(action = ConfigsScreenAction.Sync) }

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.CONFIG) }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Tabs(
                modifier = Modifier.testTag(tag = "config_server_tabs"),
                selectedTabIndex = if (state.selected.server) 1 else 0,
                items = listOf(false, true).map { server ->
                    Tab(
                        enabled = state.sections.isNotEmpty(),
                        text = getTranslation(key = if (server) "config_server" else "config_client"),
                        onClick = { store.send(action = ConfigsScreenAction.SelectKind(kind = server)) }
                    )
                }.toPersistentList()
            )
            Tabs(
                modifier = Modifier.testTag(tag = "config_flag_tabs"),
                selectedTabIndex = if (state.selected.flag) 0 else 1,
                items = listOf(true, false).map { flag ->
                    Tab(
                        enabled = state.sections.isNotEmpty(),
                        text = getTranslation(key = if (flag) "config_flags" else "config_configs"),
                        onClick = { store.send(action = ConfigsScreenAction.SelectFlag(flag = flag)) }
                    )
                }.toPersistentList()
            )
            state.section?.let { section ->
                LazyColumn(modifier = Modifier.testTag(tag = "config_sections")) {
                    item(key = section.configType) {
                        ConfigGroups(
                            search = state.search,
                            onSearchChange = { store.send(action = ConfigsScreenAction.Search(search = it)) },
                            groups = state.groups(translations = getTranslationState()),
                            enabled = section.editable,
                            onValueChange = { item, value ->
                                store.send(
                                    action = ConfigsScreenAction.UpdateValue(
                                        configType = section.configType,
                                        item = item,
                                        value = value
                                    )
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun ConfigsScreenPreview() = Preview {
    ConfigsScreen(
        sessionStore = previewStore(initialState = SessionState()),
        store = previewStore(
            initialState = ConfigsScreenState(
                sections = ConfigType.entries.map { configType ->
                    ConfigSection(
                        configType = configType,
                        editable = true,
                        items = persistentListOf(
                            ConfigItem(
                                name = "http",
                                description = "Toggles outbound networking.",
                                value = ConfigValue.Toggle(value = true)
                            )
                        )
                    )
                }.toPersistentList()
            )
        )
    )
}
