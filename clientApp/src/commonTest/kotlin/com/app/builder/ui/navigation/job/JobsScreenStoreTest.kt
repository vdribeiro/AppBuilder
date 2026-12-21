package com.app.builder.ui.navigation.job

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientConfigs
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobSchedulerStore
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.job.JobItemState

class JobsScreenStoreTest: TestCase() {

    /** Verifies that the user's pending and running jobs are waiting and the failed ones are failed, leaving out sync jobs, finished jobs and other users' jobs. */
    @Test
    fun splitsWaitingAndFailed() = runUnitTest {
        val jobStore = JobSchedulerStore(database = dependency.get().database)
        val pending = Job(userUuid = FakeData.adminUser.uuid, entityUuid = FakeData.task.uuid, entityType = EntityType.TASK, type = Job.Type.POST, payload = encode(value = FakeData.task))
        val running = Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.USER, type = Job.Type.POST, state = Job.State.RUNNING, utc = pending.utc + 1.seconds)
        val failed = Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.BUILDING, type = Job.Type.DELETE, state = Job.State.FAILED, attempt = 3)
        listOf(
            pending,
            running,
            failed,
            Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK, type = Job.Type.GET),
            Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.COMPLETE),
            Job(userUuid = FakeData.user.uuid, entityType = EntityType.TASK, type = Job.Type.POST),
        ).forEach { jobStore.upsertJob(job = it) }
        val jobUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.jobUseCases

        val store = store { JobsScreenStore(state = JobsScreenState(), jobUseCases = jobUseCases) }

        val state = store.stateFlow.first { it.waiting.size == 2 && it.failed.size == 1 }
        assertEquals(expected = listOf(pending.uuid, running.uuid), actual = state.waiting.map { it.uuid })
        assertEquals(expected = listOf(JobItemState.PENDING, JobItemState.RUNNING), actual = state.waiting.map { it.state })
        assertEquals(expected = FakeData.task.title, actual = state.waiting.first().entityName)
        assertEquals(expected = "DELETE", actual = state.failed.single().action)
        assertEquals(expected = 3, actual = state.failed.single().attempt)
    }

    /** Verifies that only a failed job that used up its attempts is retriable, and that retrying it moves it back to waiting. */
    @Test
    fun retryMovesARetriableJobBackToWaiting() = runUnitTest {
        val jobStore = JobSchedulerStore(database = dependency.get().database)
        val gaveUp = Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.FAILED, attempt = ClientConfigs.value.schedulerMaxAttempts)
        val refused = Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.BUILDING, type = Job.Type.POST, state = Job.State.FAILED, utc = gaveUp.utc + 1.seconds)
        listOf(gaveUp, refused).forEach { jobStore.upsertJob(job = it) }
        val jobUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.jobUseCases
        val store = store { JobsScreenStore(state = JobsScreenState(), jobUseCases = jobUseCases) }

        val failed = store.stateFlow.first { it.failed.size == 2 }.failed
        assertEquals(expected = listOf(true, false), actual = failed.map { it.retriable })

        store.send(action = JobsScreenAction.Retry(uuid = gaveUp.uuid))
        val state = store.stateFlow.first { it.failed.size == 1 }
        assertEquals(expected = listOf(gaveUp.uuid), actual = state.waiting.map { it.uuid })
        assertEquals(expected = 0, actual = state.waiting.single().attempt)
        assertEquals(expected = listOf(refused.uuid), actual = state.failed.map { it.uuid })
    }

    /** Verifies that dismissing the discard dialog keeps the failed job, and that confirming it cancels the job and closes the dialog. */
    @Test
    fun discardCancelsTheFailedJobAfterConfirmation() = runUnitTest {
        val jobStore = JobSchedulerStore(database = dependency.get().database)
        val failed = Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.FAILED)
        jobStore.upsertJob(job = failed)
        val jobUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.jobUseCases
        val store = store { JobsScreenStore(state = JobsScreenState(), jobUseCases = jobUseCases) }
        store.stateFlow.first { it.failed.size == 1 }

        store.send(action = JobsScreenAction.OpenDiscardDialog(uuid = failed.uuid))
        assertEquals(expected = failed.uuid, actual = store.stateFlow.first { it.discardDialogJob != null }.discardDialogJob)
        store.send(action = JobsScreenAction.DismissDiscardDialog)
        assertEquals(expected = 1, actual = store.stateFlow.first { it.discardDialogJob == null }.failed.size)

        store.send(action = JobsScreenAction.OpenDiscardDialog(uuid = failed.uuid))
        store.stateFlow.first { it.discardDialogJob != null }
        store.send(action = JobsScreenAction.Discard)
        val state = store.stateFlow.first { it.failed.isEmpty() }
        assertNull(actual = state.discardDialogJob)
        assertEquals(expected = listOf(failed.uuid), actual = jobStore.observeJobsOfUser(userUuid = FakeData.adminUser.uuid, states = setOf(Job.State.CANCELED)).first().map { it.uuid })
    }

    /** Verifies that a saved payload with a deletion time shows as a deletion named from the payload. */
    @Test
    fun deletionPayloadShowsAsDelete() = runUnitTest {
        val jobStore = JobSchedulerStore(database = dependency.get().database)
        jobStore.upsertJob(job = Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK, type = Job.Type.POST, payload = """{"title":"Old","deletedAt":"2026-12-19T09:00:00Z"}"""))
        val jobUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.jobUseCases

        val store = store { JobsScreenStore(state = JobsScreenState(), jobUseCases = jobUseCases) }

        val item = store.stateFlow.first { it.waiting.isNotEmpty() }.waiting.single()
        assertEquals(expected = "DELETE", actual = item.action)
        assertEquals(expected = "Old", actual = item.entityName)
    }
}
