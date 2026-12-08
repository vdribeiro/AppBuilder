package com.app.builder.ui.navigation.configs

import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.list.ConfigItem
import com.app.builder.ui.component.list.ConfigList
import com.app.builder.ui.component.list.ConfigValue
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.navigation.Tab
import com.app.builder.ui.core.navigation.Tabs
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Config Screen, showing one section of the flags and configs the current user may read at a time.
 * A row of tabs chooses between the client and the server, and a row below it between the flags and the configs; a tab whose section the user may not read is disabled.
 *
 * @param sessionStore The session store shared by every screen.
 * @param store The store driving the config sections displayed in the screen.
 */
@Composable
fun ConfigsScreen(
    sessionStore: Store<SessionState, Unit>,
    store: Store<ConfigScreenState, ConfigScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    Screen(
        onBackClick = { router.navigate(screen = Screen.Home, option = Router.NavOption.CLEAR) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.CONFIG) }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Tabs(
                modifier = Modifier.testTag(tag = "config_server_tabs"),
                selectedTabIndex = if (state.selected.server) 1 else 0,
                items = listOf(false, true).map { server ->
                    Tab(
                        enabled = state.has(server = server, flag = true) || state.has(server = server, flag = false),
                        text = getTranslation(key = if (server) "config_server" else "config_client"),
                        onClick = { store.send(action = ConfigScreenAction.SelectKind(kind = server)) }
                    )
                }.toPersistentList()
            )
            Tabs(
                modifier = Modifier.testTag(tag = "config_flag_tabs"),
                selectedTabIndex = if (state.selected.flag) 0 else 1,
                items = listOf(true, false).map { flag ->
                    Tab(
                        enabled = state.has(server = state.selected.server, flag = flag),
                        text = getTranslation(key = if (flag) "config_flags" else "config_configs"),
                        onClick = { store.send(action = ConfigScreenAction.SelectFlag(flag = flag)) }
                    )
                }.toPersistentList()
            )
            state.section?.let { section ->
                LazyColumn(modifier = Modifier.testTag(tag = "config_sections")) {
                    item(key = section.configType) {
                        ConfigList(
                            items = section.items,
                            enabled = section.editable,
                            onValueChange = { item, value ->
                                store.send(
                                    action = ConfigScreenAction.UpdateValue(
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
            initialState = ConfigScreenState(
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
