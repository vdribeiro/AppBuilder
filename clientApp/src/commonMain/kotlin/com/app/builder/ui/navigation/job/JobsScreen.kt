package com.app.builder.ui.navigation.job

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.feature.job.JobItem
import com.app.builder.ui.feature.job.JobItemState
import com.app.builder.ui.feature.job.JobList
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Jobs Screen: the current user's background jobs on this device, the ones waiting or being sent and the ones that failed.
 *
 * @param store Provides the jobs screen state and receives its actions.
 */
@Composable
fun JobsScreen(store: Store<JobsScreenState, JobsScreenAction>) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            TopActionBar(
                title = "jobs_title",
                onBackClick = { router.back() }
            )
        },
    ) {
        JobList(
            waiting = state.waiting,
            failed = state.failed,
            onRetryClick = { store.send(action = JobsScreenAction.Retry(uuid = it)) },
        )
    }
}

@PreviewLightDark
@Composable
private fun JobsScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "jobs_title" to "Jobs",
            "jobs_waiting" to "Waiting to sync",
            "jobs_failed" to "Failed",
            "jobs_state_pending" to "Waiting",
            "jobs_state_failed" to "Failed",
            "jobs_retry" to "Retry",
            "registry_request_type_post" to "Saved",
            "registry_entity_type_task" to "Task",
        )
    )
    JobsScreen(
        store = previewStore(
            initialState = JobsScreenState(
                waiting = persistentListOf(JobItem(uuid = uuid(), action = "POST", entityType = EntityType.TASK, entityName = "Replace the lobby lights", utc = Instant.parse(input = "2026-12-19T09:30:00Z"))),
                failed = persistentListOf(JobItem(uuid = uuid(), action = "POST", entityType = EntityType.TASK, entityName = "Check the boiler", utc = Instant.parse(input = "2026-12-18T16:05:00Z"), state = JobItemState.FAILED, attempt = 5, retriable = true)),
            )
        )
    )
}
