package com.app.builder.ui.navigation.job

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientConfigs
import com.app.builder.domain.EntityType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobSchedulerStore
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class JobsScreenTest: TestCase() {

    /**
     * Renders the jobs screen of the admin user.
     *
     * @return The [JobsScreenStore] rendered.
     */
    private suspend fun ComposeUiTest.setJobsScreen(): JobsScreenStore {
        val jobUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.jobUseCases
        val store = store { JobsScreenStore(state = JobsScreenState(), jobUseCases = jobUseCases) }
        setUI { JobsScreen(store = store) }
        return store
    }

    /** Verifies that the screen tells there are no jobs when the user has none. */
    @Test
    fun noJobs() = runUITest {
        setJobsScreen()

        onNodeWithTag(testTag = "jobs_empty").assertIsDisplayed()
        onNodeWithTag(testTag = "jobs_failed").assertDoesNotExist()
    }

    /** Verifies that a failed job that used up its attempts shows a retry button, which moves it back to waiting, and that a refused job shows none. */
    @Test
    fun retryButtonMovesAJobBackToWaiting() = runUITest {
        val jobStore = JobSchedulerStore(database = dependency.get().database)
        val gaveUp = Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.FAILED, attempt = ClientConfigs.value.schedulerMaxAttempts)
        val refused = Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.BUILDING, type = Job.Type.POST, state = Job.State.FAILED)
        listOf(gaveUp, refused).forEach { jobStore.upsertJob(job = it) }
        val store = setJobsScreen()

        waitUntil { store.state.failed.size == 2 }
        onNodeWithTag(testTag = "jobs_failed").assertIsDisplayed()
        onNodeWithTag(testTag = "${refused.uuid}_retry").assertDoesNotExist()
        onNodeWithTag(testTag = "${gaveUp.uuid}_retry").assertIsDisplayed().performClick()

        waitUntil { store.state.failed.size == 1 }
        assertEquals(expected = listOf(gaveUp.uuid), actual = store.state.waiting.map { it.uuid })
        onNodeWithTag(testTag = "jobs_waiting").assertIsDisplayed()
        onNodeWithTag(testTag = gaveUp.uuid.toString()).assertIsDisplayed()
    }
}
