package com.app.builder.ui.navigation.registry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.locale.toInstant
import com.app.builder.domain.user.User
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.registry.RegistryReport
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.UserLinkPicker
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Registry Report Screen, showing a report of the registries of a user over a range: the registries of the requests the user made and of the events of its account, newest first.
 * The report button of the top action bar closes the report.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The registry filters shared by every registry screen.
 * @param userFiltersStore The user filters shared by every user screen.
 * @param userPickerStore The store of the picker that chooses the user the report is for.
 * @param store Provides the report state and receives its actions.
 */
@Composable
fun RegistryReportScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    userFiltersStore: Store<FiltersState, FiltersAction>,
    userPickerStore: Store<LinkPickerState<User, UserItem>, LinkPickerAction>,
    store: Store<RegistryReportScreenState, RegistryReportScreenAction>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current
    val splitScreen = LocalSplitScreen.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore.takeIf { splitScreen },
                onReportClick = { router.back() },
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.REGISTRY) },
    ) {
        RegistryReport(
            userName = state.userName,
            onUserClick = { userPickerStore.send(action = LinkPickerAction.Open(picked = setOfNotNull(state.userUuid))) },
            from = state.from.toString(),
            onFromChange = { utc -> utc.toInstant()?.let { store.send(action = RegistryReportScreenAction.ChangeFrom(from = it)) } },
            to = state.to.toString(),
            onToChange = { utc -> utc.toInstant()?.let { store.send(action = RegistryReportScreenAction.ChangeTo(to = it)) } },
            logins = state.logins.toString(),
            tagWarnings = state.tagWarnings.toString(),
            lastActivity = state.lastActivity?.toString(),
            items = state.items,
            onClick = { item -> item.registryUuid?.let { store.send(action = RegistryReportScreenAction.SelectRegistry(registryUuid = it)) } },
        )
    }

    UserLinkPicker(
        store = userPickerStore,
        filtersStore = userFiltersStore,
        title = "report_registry_pick_user",
        onConfirm = { users -> users.firstOrNull()?.let { store.send(action = RegistryReportScreenAction.ChangeUser(userUuid = it.uuid)) } }
    )
}

@PreviewLightDark
@Composable
private fun RegistryReportScreenPreview() = Preview {
    RegistryReportScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        userFiltersStore = previewStore(initialState = FiltersState()),
        userPickerStore = previewStore(initialState = LinkPickerState()),
        store = previewStore(initialState = RegistryReportScreenState(userName = "Vitor Ribeiro"))
    )
}
