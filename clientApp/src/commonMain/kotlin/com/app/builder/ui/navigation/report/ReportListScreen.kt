package com.app.builder.ui.navigation.report

import kotlinx.collections.immutable.toImmutableList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.config.ClientFlags
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.list.ReportItem
import com.app.builder.ui.component.list.ReportList
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Report List Screen, showing the kinds of report enabled by the client feature flags, with the one currently open selected.
 * Clicking a report opens its screen.
 *
 * @param sessionStore The session store shared by every screen.
 */
@Composable
fun ReportListScreen(
    sessionStore: Store<SessionState, Unit>,
) {
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()

    val router = LocalRouter.current
    val selected = (router.backStack.lastOrNull { it is Screen.ReportDetail } as? Screen.ReportDetail)?.report

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.REPORT) },
    ) {
        ReportList(
            items = ReportType.entries
                .filter { it.enabled(flags) }
                .map { ReportItem(name = it.translationKey, description = it.descriptionKey, icon = it.icon, selected = it == selected) }
                .toImmutableList(),
            onClick = { item ->
                ReportType.entries.firstOrNull { it.translationKey == item.name }?.let { router.navigate(screen = Screen.ReportDetail(report = it), option = Router.NavOption.REPLACE_LAST) }
            }
        )
    }
}

@PreviewLightDark
@Composable
private fun ReportListScreenPreview() = Preview {
    ReportListScreen(
        sessionStore = previewStore(initialState = SessionState()),
    )
}
