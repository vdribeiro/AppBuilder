package com.app.builder.ui.navigation.dashboard

import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.security.uuid
import com.app.builder.domain.task.Task
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.dashboard.Dashboard
import com.app.builder.ui.feature.dashboard.DashboardSync
import com.app.builder.ui.feature.dashboard.DashboardTime
import com.app.builder.ui.feature.task.TaskItem
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Dashboard Screen, showing the current user's time worked, tasks to do, linked equipments and sync status.
 *
 * @param sessionStore The session store shared by every screen.
 * @param store Provides the dashboard state and receives its actions.
 */
@Composable
fun DashboardScreen(
    sessionStore: Store<SessionState, Unit>,
    store: Store<DashboardScreenState, DashboardScreenAction>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    Screen(
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.DASHBOARD) },
    ) {
        Dashboard(
            time = state.time,
            tasks = state.tasks,
            equipments = state.equipments,
            sync = state.sync,
            onTimeClick = { store.send(action = DashboardScreenAction.OpenTimePunches) },
            onTasksClick = { store.send(action = DashboardScreenAction.OpenTasks) },
            onEquipmentsClick = { store.send(action = DashboardScreenAction.OpenEquipments) },
            onSyncClick = { store.send(action = DashboardScreenAction.OpenJobs) },
        )
    }
}

@PreviewLightDark
@Composable
private fun DashboardScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "dashboard_time" to "My time",
            "dashboard_clocked_in" to "Clocked in since %1\$s",
            "dashboard_day" to "Last 24 hours",
            "dashboard_week" to "Last 7 days",
            "dashboard_tasks" to "My tasks",
            "dashboard_sync" to "Sync",
            "dashboard_sync_waiting" to "Waiting to sync",
            "dashboard_sync_failed" to "Failed",
            "dashboard_open" to "See all",
        )
    )
    DashboardScreen(
        sessionStore = previewStore(initialState = SessionState()),
        store = previewStore(
            initialState = DashboardScreenState(
                time = DashboardTime(clockedInSince = Instant.parse(input = "2026-12-21T08:30:00Z"), day = 3.hours, week = 24.hours),
                tasks = persistentListOf(TaskItem(task = Task(title = "Replace the lobby lights", userUuid = uuid()))),
                sync = DashboardSync(waiting = 2),
            )
        ),
    )
}
