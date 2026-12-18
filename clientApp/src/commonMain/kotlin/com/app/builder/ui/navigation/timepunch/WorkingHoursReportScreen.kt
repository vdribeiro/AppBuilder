package com.app.builder.ui.navigation.timepunch

import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.locale.toInstant
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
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
import com.app.builder.ui.feature.timepunch.ShiftItem
import com.app.builder.ui.feature.timepunch.WorkingHoursReport
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.UserLinkPicker
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Working Hours Report Screen, showing the hours a user worked over a range, shift by shift, and changing the user, the range and the longest shift allowed.
 * The longest shift allowed takes whole hours, and no limit while it is empty.
 * The report button of the top action bar closes the report.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The time punch filters shared by every time punch screen, shown when the time punch list is beside this screen.
 * @param userFiltersStore The user list filters, shown in the user picker.
 * @param userPickerStore Provides the user picker state and receives its actions.
 * @param store Provides the working hours report state and receives its actions.
 */
@Composable
fun WorkingHoursReportScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    userFiltersStore: Store<FiltersState, FiltersAction>,
    userPickerStore: Store<LinkPickerState<User, UserItem>, LinkPickerAction>,
    store: Store<WorkingHoursReportScreenState, WorkingHoursReportScreenAction>,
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
                entityType = EntityType.TIME_PUNCH,
                onReportClick = { router.back() },
                onAddClick = if (splitScreen) {
                    { router.navigate(screen = Screen.TimePunchDetail(uuid = uuid().toString(), new = true), option = Router.NavOption.REPLACE_LAST) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.TIME_PUNCH) },
    ) {
        WorkingHoursReport(
            userName = state.userName,
            onUserClick = { userPickerStore.send(action = LinkPickerAction.Open(picked = setOfNotNull(state.userUuid))) },
            from = state.from.toString(),
            onFromChange = { utc -> utc.toInstant()?.let { store.send(action = WorkingHoursReportScreenAction.ChangeFrom(from = it)) } },
            to = state.to.toString(),
            onToChange = { utc -> utc.toInstant()?.let { store.send(action = WorkingHoursReportScreenAction.ChangeTo(to = it)) } },
            maxShiftHours = state.maxShiftHours?.toString().orEmpty(),
            onMaxShiftHoursChange = { text ->
                if (text.all { it.isDigit() } && (text.isEmpty() || text.toIntOrNull() != null)) store.send(action = WorkingHoursReportScreenAction.ChangeMaxShiftHours(hours = text.toIntOrNull()))
            },
            onlyWarnings = state.onlyWarnings,
            onOnlyWarningsChange = { store.send(action = WorkingHoursReportScreenAction.ChangeOnlyWarnings(onlyWarnings = it)) },
            total = state.total,
            shifts = state.shifts,
        )
    }

    UserLinkPicker(
        store = userPickerStore,
        filtersStore = userFiltersStore,
        title = "report_working_hours_pick_user",
        onConfirm = { users -> users.firstOrNull()?.let { store.send(action = WorkingHoursReportScreenAction.ChangeUser(userUuid = it.uuid)) } }
    )
}

@PreviewLightDark
@Composable
private fun WorkingHoursReportScreenPreview() = Preview {
    WorkingHoursReportScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        userFiltersStore = previewStore(initialState = FiltersState()),
        userPickerStore = previewStore(initialState = LinkPickerState()),
        store = previewStore(
            initialState = WorkingHoursReportScreenState(
                userName = "Vitor Ribeiro",
                total = "8h 0m",
                shifts = persistentListOf(ShiftItem(uuid = "1", start = "2026-11-09T22:00:00Z", end = "2026-11-10T06:00:00Z", duration = "8h 0m"))
            )
        )
    )
}
