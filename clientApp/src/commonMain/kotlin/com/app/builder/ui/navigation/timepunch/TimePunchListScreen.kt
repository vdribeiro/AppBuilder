package com.app.builder.ui.navigation.timepunch

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.core.button.Fab
import com.app.builder.ui.core.button.FloatingActionButtonPadding
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.overlay.Tooltip
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.timepunch.TimePunchItem
import com.app.builder.ui.feature.timepunch.TimePunchList
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Time Punch List Screen, showing the list of time punches, the button that opens the working hours report and, to a signed-in user, the floating button to punch the clock.
 * A punch also asks for the location of this device to be recorded.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The time punch filters shared by every time punch screen.
 * @param store Provides the time punch list state and receives its actions.
 */
@Composable
fun TimePunchListScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    store: Store<TimePunchListScreenState, TimePunchListScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    LaunchedEffect(Unit) { store.send(action = TimePunchListScreenAction.SyncTimePunches) }

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                entityType = EntityType.TIME_PUNCH,
                onReportClick = if (flags.timePunchReports) {
                    { router.navigate(screen = Screen.TimePunchReport, option = Router.NavOption.REPLACE_LAST) }
                } else null,
                onAddClick = { router.navigate(screen = Screen.TimePunchDetail(uuid = uuid().toString(), new = true), option = Router.NavOption.REPLACE_LAST) },
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.TIME_PUNCH) },
        floatingActionButton = if (state.userUuid != null && state.punchable) {
            {
                Tooltip(text = getTranslation(key = "time_punch_punch")) {
                    Fab(
                        modifier = Modifier.testTag(tag = "time_punch_punch"),
                        onClick = { store.send(action = TimePunchListScreenAction.Punch) },
                        content = { Icon(imageVector = Icons.Default.TouchApp, contentDescription = getTranslation(key = "time_punch_punch")) }
                    )
                }
            }
        } else null,
    ) {
        TimePunchList(
            items = state.timePunches,
            visibleProperties = state.visibleProperties,
            selectedUuid = state.openTimePunchUuid,
            scrollToUuid = state.selectedTimePunchUuid,
            contentPadding = if (state.userUuid != null) FloatingActionButtonPadding else PaddingValues(),
            onClick = { store.send(action = TimePunchListScreenAction.SelectTimePunch(timePunchUuid = it.timePunch.uuid.toString())) }
        )
    }
}

@PreviewLightDark
@Composable
private fun TimePunchListScreenPreview() = Preview {
    val userUuid = uuid()
    TimePunchListScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        store = previewStore(
            initialState = TimePunchListScreenState(
                timePunches = persistentListOf(
                    TimePunchItem(
                        timePunch = TimePunch(userUuid = userUuid, time = Instant.parse(input = "2026-11-09T09:00:00Z")),
                        userName = "Vitor Ribeiro"
                    )
                ),
                visibleProperties = persistentSetOf(TimePunch.Property.USER_NAME, TimePunch.Property.TIME, TimePunch.Property.SOURCE, TimePunch.Property.WARNING),
                userUuid = userUuid
            )
        )
    )
}
