package com.app.builder.domain.scheduler

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.http.RequiredUpdate
import com.app.builder.data.http.plugin.InternetDisabledException
import com.app.builder.domain.EntityType
import com.app.builder.domain.clock.ClockService
import com.app.builder.test.TestCase

class JobSchedulerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(scheduler = true) }
        ClientConfigs.set { it.copy(schedulerRetryJitter = 0.0) }
    }

    /** [JobFactory] fixture that resolves every job to a fixed result and records resolved jobs. */
    private class FakeJobFactory(private val result: JobResult = JobResult.Success): JobFactory {
        /** Jobs that have been resolved by this factory, in resolution order. */
        val resolvedJobs = mutableListOf<Job>()
        override fun resolve(job: Job): suspend () -> JobResult = {
            resolvedJobs.add(element = job)
            result
        }
    }

    /** [JobFactory] fixture that throws a given throwable for a number of attempts before succeeding. */
    private class ThrowingJobFactory(private val throwable: Throwable, private val failuresBeforeSuccess: Int = Int.MAX_VALUE): JobFactory {
        /** Number of resolution attempts made so far. */
        private var attempts = 0
        override fun resolve(job: Job): suspend () -> JobResult = {
            attempts++
            if (attempts <= failuresBeforeSuccess) throw throwable else JobResult.Success
        }
    }

    /** [JobFactory] fixture that returns results from a fixed sequence, repeating the last one. */
    private class SequencedJobFactory(private val results: List<JobResult>): JobFactory {
        /** Position of the next result to return from [results]. */
        private var index = 0
        override fun resolve(job: Job): suspend () -> JobResult = {
            val result = results.getOrElse(index = index) { results.last() }
            index++
            result
        }
    }

    /** [JobFactory] fixture whose jobs signal that they started and then suspend until canceled. */
    private class SuspendingJobFactory: JobFactory {
        /** Completes once a job has begun executing. */
        val started = CompletableDeferred<Unit>()
        override fun resolve(job: Job): suspend () -> JobResult = {
            started.complete(value = Unit)
            awaitCancellation()
        }
    }

    /** [JobFactory] fixture whose first job waits for [release] before succeeding, while every later job succeeds at once. */
    private class GatedJobFactory: JobFactory {
        /** Completes once the first job has begun executing. */
        val started = CompletableDeferred<Unit>()
        /** Lets the first job finish once completed. */
        val release = CompletableDeferred<Unit>()
        override fun resolve(job: Job): suspend () -> JobResult = {
            if (started.complete(value = Unit)) release.await()
            JobResult.Success
        }
    }

    /** [JobFactory] fixture that reports its own cancellation as a result instead of throwing, mirroring a canceled HTTP call surfacing through [JobResult.Error]. */
    private class CancellationReportingJobFactory: JobFactory {
        /** Completes once a job has begun executing. */
        val started = CompletableDeferred<Unit>()
        override fun resolve(job: Job): suspend () -> JobResult = {
            started.complete(value = Unit)
            try {
                awaitCancellation()
            } catch (throwable: CancellationException) {
                JobResult.Error(error = throwable)
            }
        }
    }

    /** [JobStore] fixture whose every operation throws, for verifying failures are swallowed. */
    private class ThrowingJobStore: JobStore {
        override fun observePendingJobs(): Flow<List<Job>> = flow { throw IllegalStateException("boom") }
        override fun observeActiveJobs(): Flow<List<Job>> = flow { throw IllegalStateException("boom") }
        override fun observeJobsOfUser(userUuid: Uuid, states: Set<Job.State>): Flow<List<Job>> = flow { throw IllegalStateException("boom") }
        override suspend fun upsertJob(job: Job): Boolean = throw IllegalStateException("boom")
        override suspend fun cancelPendingJobs(job: Job): Boolean = throw IllegalStateException("boom")
        override suspend fun getDuplicateJobsCount(job: Job): Long = throw IllegalStateException("boom")
        override suspend fun resetZombieJobs(): Long = throw IllegalStateException("boom")
        override suspend fun purgeFinishedJobs(): Long = throw IllegalStateException("boom")
        override suspend fun updateJobStateAndAttempt(job: Job): Boolean = throw IllegalStateException("boom")
        override suspend fun getActiveEntityUuids(entityType: EntityType): Set<Uuid> = throw IllegalStateException("boom")
    }

    /** [ClockService] fixture that reports a fixed trusted state. */
    private class FakeClockService(trusted: Boolean = true): ClockService {
        override val trusted = MutableStateFlow(value = trusted)
        override fun start() {}
        override suspend fun stop() {}
    }

    /** Verifies queuing a job with the append conflict policy keeps both jobs pending. */
    @Test
    fun queueWithAppendPolicy() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.TRANSLATION, type = Job.Type.POST, conflictPolicy = Job.ConflictPolicy.APPEND)
        scheduler.queue(job = job)
        scheduler.queue(job = job.copy(uuid = uuid()))

        assertEquals(expected = 2, actual = jobStore.jobs.value.count { it.entityType == EntityType.TRANSLATION && it.state == Job.State.PENDING })
    }

    /** Verifies queuing a job with the ignore conflict policy keeps only one job pending. */
    @Test
    fun queueWithIgnorePolicy() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)
        scheduler.queue(job = job)
        scheduler.queue(job = job.copy(uuid = uuid()))

        assertEquals(expected = 1, actual = jobStore.jobs.value.count { it.entityType == EntityType.CLIENT_FLAG && it.state == Job.State.PENDING })
    }

    /** Verifies queuing a job with the replace conflict policy cancels the previous pending job. */
    @Test
    fun queueWithReplacePolicy() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.TRANSLATION, type = Job.Type.POST, conflictPolicy = Job.ConflictPolicy.REPLACE)
        scheduler.queue(job = job)
        scheduler.queue(job = job.copy(uuid = uuid()))

        assertEquals(expected = 1, actual = jobStore.jobs.value.count { it.entityType == EntityType.TRANSLATION && it.state == Job.State.PENDING })
        assertEquals(expected = 1, actual = jobStore.jobs.value.count { it.entityType == EntityType.TRANSLATION && it.state == Job.State.CANCELED })
    }

    /** Verifies canceling a job cancels the pending jobs of the same blueprint and leaves the others pending. */
    @Test
    fun cancel() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.TRANSLATION, type = Job.Type.POST)
        scheduler.queue(job = job)
        scheduler.queue(job = job.copy(uuid = uuid(), type = Job.Type.DELETE))

        scheduler.cancel(job = job.copy(uuid = uuid()))

        assertEquals(expected = listOf(Job.Type.POST), actual = jobStore.jobs.value.filter { it.state == Job.State.CANCELED }.map { it.type })
        assertEquals(expected = listOf(Job.Type.DELETE), actual = jobStore.jobs.value.filter { it.state == Job.State.PENDING }.map { it.type })
    }

    /** Verifies a job queued while the scheduler is disabled is resolved immediately. */
    @Test
    fun queueWhenSchedulerDisabled() = runUnitTest {
        ClientFlags.set { it.copy(scheduler = false) }
        val jobFactory = FakeJobFactory()
        val scheduler = JobScheduler(jobStore = LocalJobStore(), jobFactory = jobFactory, clockService = FakeClockService())

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)
        scheduler.queue(job = job)

        assertEquals(expected = listOf(job), actual = jobFactory.resolvedJobs)
    }

    /** Verifies starting the scheduler executes pending jobs when online and the clock is trusted. */
    @Test
    fun startExecutesPendingJobsWhenOnlineAndTrusted() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = FakeJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        scheduler.stop()

        assertEquals(expected = Job.State.COMPLETE, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }

    /** Verifies a running scheduler holds pending jobs while the scheduler flag is off and executes them once it turns on. */
    @Test
    fun pendingJobsWaitForTheSchedulerFlag() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)
        scheduler.queue(job = job)

        ClientFlags.set { it.copy(scheduler = false) }
        scheduler.start()
        testScheduler.runCurrent()
        assertEquals(expected = Job.State.PENDING, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)

        ClientFlags.set { it.copy(scheduler = true) }
        jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.state == Job.State.COMPLETE } }
        scheduler.stop()
    }

    /** Verifies starting the scheduler does not execute jobs while the clock is untrusted. */
    @Test
    fun startDoesNotExecuteJobsWhenClockIsUntrusted() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = FakeJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService(trusted = false))
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        scheduler.stop()

        assertEquals(expected = Job.State.PENDING, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }

    /** Verifies entity-targeted jobs execute before a global job for the same entity type. */
    @Test
    fun targetedJobsExecuteBeforeGlobalJobForSameEntity() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = FakeJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val userUuid = uuid()
        val targetedJob = Job(userUuid = userUuid, entityUuid = uuid(), entityType = EntityType.TASK, type = Job.Type.POST)
        val globalJob = Job(userUuid = userUuid, entityType = EntityType.TASK, type = Job.Type.GET)

        scheduler.queue(job = globalJob)
        scheduler.queue(job = targetedJob)
        scheduler.start()
        scheduler.stop()

        assertEquals(expected = listOf(targetedJob.uuid, globalJob.uuid), actual = jobFactory.resolvedJobs.map { it.uuid })
        assertEquals(expected = Job.State.COMPLETE, actual = jobStore.jobs.value.first { it.uuid == targetedJob.uuid }.state)
        assertEquals(expected = Job.State.COMPLETE, actual = jobStore.jobs.value.first { it.uuid == globalJob.uuid }.state)
    }

    /** Verifies a retry job result reschedules the job until it eventually succeeds. */
    @Test
    fun retryResultReschedulesJobUntilItSucceeds() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = SequencedJobFactory(results = listOf(JobResult.Retry, JobResult.Success))
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.state == Job.State.COMPLETE } }
        scheduler.stop()

        val saved = jobStore.jobs.value.first { it.uuid == job.uuid }
        assertEquals(expected = Job.State.COMPLETE, actual = saved.state)
        assertEquals(expected = 1, actual = saved.attempt)
    }

    /** Verifies a retry job result fails the job once the max attempt count is exceeded. */
    @Test
    fun retryResultFailsJobWhenMaxAttemptsExceeded() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(result = JobResult.Retry), clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET, attempt = ClientConfigs.value.schedulerMaxAttempts)

        scheduler.queue(job = job)
        scheduler.start()
        scheduler.stop()

        assertEquals(expected = Job.State.FAILED, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }

    /** Verifies an unauthorized job result keeps the job pending for later without spending an attempt, even one already at the max attempt count. */
    @Test
    fun unauthorizedResultKeepsJobPendingWithoutSpendingAnAttempt() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(result = JobResult.Unauthorized), clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET, attempt = ClientConfigs.value.schedulerMaxAttempts)

        scheduler.queue(job = job)
        scheduler.start()
        val saved = jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.nextAttemptAt != null } }.first { it.uuid == job.uuid }
        scheduler.stop()

        assertEquals(expected = Job.State.PENDING, actual = saved.state)
        assertEquals(expected = job.attempt, actual = saved.attempt)
    }

    /** Verifies that a job refused for its app version stays pending without spending an attempt, and runs once no update is required. */
    @Test
    fun updateRequiredResultKeepsJobPendingUntilUpdated() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = object: JobFactory {
            var resolved = 0
            override fun resolve(job: Job): suspend () -> JobResult = {
                resolved++
                if (resolved == 1) RequiredUpdate.set { RequiredUpdate(link = null) }
                if (RequiredUpdate.value != null) JobResult.UpdateRequired else JobResult.Success
            }
        }
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        RequiredUpdate.flow.first { it != null }
        val saved = jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.state == Job.State.PENDING } }.first { it.uuid == job.uuid }
        assertEquals(expected = 0, actual = saved.attempt)

        RequiredUpdate.reset()
        jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.state == Job.State.COMPLETE } }
        scheduler.stop()
    }

    /** Verifies an error job result fails the job. */
    @Test
    fun errorResultFailsJob() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = FakeJobFactory(result = JobResult.Error(error = IllegalStateException("boom")))
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        scheduler.stop()

        assertEquals(expected = Job.State.FAILED, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }

    /** Verifies a job factory throwing an internet-disabled exception reschedules the job until it succeeds. */
    @Test
    fun jobFactoryThrowingInternetDisabledExceptionReschedulesJobUntilItSucceeds() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = ThrowingJobFactory(throwable = InternetDisabledException(), failuresBeforeSuccess = 1)
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.state == Job.State.COMPLETE } }
        scheduler.stop()

        val saved = jobStore.jobs.value.first { it.uuid == job.uuid }
        assertEquals(expected = Job.State.COMPLETE, actual = saved.state)
        assertEquals(expected = 1, actual = saved.attempt)
    }

    /** Verifies a job factory throwing a generic exception fails the job. */
    @Test
    fun jobFactoryThrowingGenericExceptionFailsJob() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = ThrowingJobFactory(throwable = IllegalStateException("boom")), clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        scheduler.stop()

        assertEquals(expected = Job.State.FAILED, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }

    /** Verifies job store failures during queuing are swallowed regardless of conflict policy. */
    @Test
    fun queueSwallowsJobStoreFailures() = runUnitTest {
        val scheduler = JobScheduler(jobStore = ThrowingJobStore(), jobFactory = FakeJobFactory(), clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job.copy(conflictPolicy = Job.ConflictPolicy.APPEND))
        scheduler.queue(job = job.copy(conflictPolicy = Job.ConflictPolicy.REPLACE))
        scheduler.queue(job = job.copy(conflictPolicy = Job.ConflictPolicy.IGNORE))
    }

    /** Verifies that active jobs include pending and running jobs, and drop them once they complete. */
    @Test
    fun observeActiveJobsFollowsJobStates() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        assertTrue(actual = scheduler.observeActiveJobs().first().isEmpty())

        scheduler.queue(job = job)
        assertEquals(expected = listOf(job.uuid), actual = scheduler.observeActiveJobs().first().map { it.uuid })

        jobStore.updateJobStateAndAttempt(job = job.copy(state = Job.State.RUNNING))
        assertEquals(expected = listOf(job.uuid), actual = scheduler.observeActiveJobs().first().map { it.uuid })

        jobStore.updateJobStateAndAttempt(job = job.copy(state = Job.State.COMPLETE))
        assertTrue(actual = scheduler.observeActiveJobs().first().isEmpty())
    }

    /** Verifies that a job store failure while observing active jobs is reported as no active jobs. */
    @Test
    fun observeActiveJobsSwallowsJobStoreFailures() = runUnitTest {
        val scheduler = JobScheduler(jobStore = ThrowingJobStore(), jobFactory = FakeJobFactory(), clockService = FakeClockService())

        assertTrue(actual = scheduler.observeActiveJobs().first().isEmpty())
    }

    /** Verifies job store failures during start are swallowed. */
    @Test
    fun startSwallowsJobStoreFailures() = runUnitTest {
        val scheduler = JobScheduler(jobStore = ThrowingJobStore(), jobFactory = FakeJobFactory(), clockService = FakeClockService())

        scheduler.start()
        scheduler.stop()
    }

    /** Verifies that a job left in the running state before startup is recovered by resetZombieJobs and executed to completion. */
    @Test
    fun resetZombieJobsRecoversARunningJobPresentAtStartup() = runUnitTest {
        val jobStore = LocalJobStore()
        val zombieJob = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET, state = Job.State.RUNNING)
        jobStore.upsertJob(job = zombieJob)
        val jobFactory = FakeJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())

        scheduler.start()
        scheduler.stop()

        assertEquals(expected = Job.State.COMPLETE, actual = jobStore.jobs.value.first { it.uuid == zombieJob.uuid }.state)
    }

    /** Verifies that starting the scheduler deletes the complete and canceled jobs and keeps the failed ones. */
    @Test
    fun startPurgesFinishedJobs() = runUnitTest {
        val jobStore = LocalJobStore()
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.POST)
        val complete = job.copy(uuid = uuid(), state = Job.State.COMPLETE)
        val canceled = job.copy(uuid = uuid(), state = Job.State.CANCELED)
        val failed = job.copy(uuid = uuid(), state = Job.State.FAILED)
        listOf(complete, canceled, failed).forEach { jobStore.upsertJob(job = it) }
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())

        scheduler.start()
        scheduler.stop()

        assertEquals(expected = listOf(failed), actual = jobStore.jobs.value)
    }

    /** Verifies that retry puts a job that used up its attempts back to pending with its attempts cleared, and leaves a refused job failed. */
    @Test
    fun retryOnlyPutsBackRetriableJobs() = runUnitTest {
        val jobStore = LocalJobStore()
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.FAILED)
        val gaveUp = job.copy(uuid = uuid(), attempt = ClientConfigs.value.schedulerMaxAttempts, nextAttemptAt = now())
        val refused = job.copy(uuid = uuid(), attempt = 1)
        listOf(gaveUp, refused).forEach { jobStore.upsertJob(job = it) }
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())

        assertTrue(actual = scheduler.retry(job = gaveUp))
        assertFalse(actual = scheduler.retry(job = refused))

        val jobs = jobStore.jobs.value.associateBy { it.uuid }
        assertEquals(expected = gaveUp.copy(state = Job.State.PENDING, attempt = 0, nextAttemptAt = null), actual = jobs[gaveUp.uuid])
        assertEquals(expected = refused, actual = jobs[refused.uuid])
    }

    /** Verifies that discard cancels a failed job and leaves a pending job as it is. */
    @Test
    fun discardOnlyCancelsFailedJobs() = runUnitTest {
        val jobStore = LocalJobStore()
        val failed = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.FAILED, attempt = 1)
        val pending = failed.copy(uuid = uuid(), state = Job.State.PENDING, attempt = 0)
        listOf(failed, pending).forEach { jobStore.upsertJob(job = it) }
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())

        assertTrue(actual = scheduler.discard(job = failed))
        assertFalse(actual = scheduler.discard(job = pending))

        val jobs = jobStore.jobs.value.associateBy { it.uuid }
        assertEquals(expected = failed.copy(state = Job.State.CANCELED), actual = jobs[failed.uuid])
        assertEquals(expected = pending, actual = jobs[pending.uuid])
    }

    /** Verifies that a job queued while another job of its chain is running is dispatched once that chain is released. */
    @Test
    fun aJobQueuedWhileItsChainRunsIsDispatchedOnceTheChainIsReleased() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = GatedJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val first = Job(userUuid = Uuid.NIL, entityType = EntityType.REGISTRY, type = Job.Type.GET)
        val second = first.copy(uuid = uuid(), utc = first.utc + 1.milliseconds)

        scheduler.queue(job = first)
        scheduler.start()
        jobFactory.started.await()
        scheduler.queue(job = second)
        jobStore.jobs.first { jobs -> jobs.any { it.uuid == second.uuid } }
        jobFactory.release.complete(value = Unit)

        jobStore.jobs.first { jobs -> jobs.size == 2 && jobs.all { it.state == Job.State.COMPLETE } }
        scheduler.stop()
    }


    @Test
    fun startTwiceIsSafe() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = FakeJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        scheduler.start()
        scheduler.stop()

        assertEquals(expected = listOf(job.uuid), actual = jobFactory.resolvedJobs.map { it.uuid })
        assertEquals(expected = Job.State.COMPLETE, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }

    /** Verifies that a job still executing when the scheduler stops is left running rather than marked failed. */
    @Test
    fun stoppingMidJobLeavesTheJobRunning() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = SuspendingJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        jobFactory.started.await()
        scheduler.stop()

        assertEquals(expected = Job.State.RUNNING, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }

    /** Verifies that a job interrupted by stop is requeued by the zombie cleanup and completed on the next start. */
    @Test
    fun aJobInterruptedByStopIsRecoveredOnTheNextStart() = runUnitTest {
        val jobStore = LocalJobStore()
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)
        val suspendingJobFactory = SuspendingJobFactory()
        val interruptedScheduler = JobScheduler(jobStore = jobStore, jobFactory = suspendingJobFactory, clockService = FakeClockService())

        interruptedScheduler.queue(job = job)
        interruptedScheduler.start()
        suspendingJobFactory.started.await()
        interruptedScheduler.stop()

        val jobFactory = FakeJobFactory()
        val restartedScheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        restartedScheduler.start()
        restartedScheduler.stop()

        assertEquals(expected = listOf(job.uuid), actual = jobFactory.resolvedJobs.map { it.uuid })
        assertEquals(expected = Job.State.COMPLETE, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }

    /** Verifies that a job reporting its cancellation as an error result, rather than throwing, is still left running. */
    @Test
    fun stoppingMidJobLeavesTheJobRunningWhenCancellationIsReportedAsAResult() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = CancellationReportingJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        jobFactory.started.await()
        scheduler.stop()

        assertEquals(expected = Job.State.RUNNING, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }

    /** Verifies a retried job is deferred behind a backoff deadline rather than being queued for immediate re-execution. */
    @Test
    fun retryDefersJobBehindBackoffDeadline() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = SequencedJobFactory(results = listOf(JobResult.Retry, JobResult.Success))
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        val deferred = jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.state == Job.State.PENDING && it.attempt == 1 } }.first { it.uuid == job.uuid }
        val deadline = assertNotNull(actual = deferred.nextAttemptAt)
        assertEquals(expected = now() + ClientConfigs.value.schedulerRetryDelay.milliseconds, actual = deadline)

        jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.state == Job.State.COMPLETE } }
        scheduler.stop()
        assertTrue(actual = now() >= deadline, message = "the job ran before its deadline")
    }

    /** Verifies the backoff doubles between attempts. */
    @Test
    fun retryBackoffDoublesBetweenAttempts() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = SequencedJobFactory(results = listOf(JobResult.Retry, JobResult.Retry, JobResult.Success))
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)
        val delay = ClientConfigs.value.schedulerRetryDelay

        val queuedAt = now()

        scheduler.queue(job = job)
        scheduler.start()
        val first = jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.attempt == 1 && it.nextAttemptAt != null } }.first { it.uuid == job.uuid }
        val firstDeadline = assertNotNull(actual = first.nextAttemptAt)
        assertEquals(expected = delay.milliseconds, actual = firstDeadline - queuedAt)

        val second = jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.attempt == 2 && it.nextAttemptAt != null } }.first { it.uuid == job.uuid }
        assertEquals(expected = (delay * 2).milliseconds, actual = assertNotNull(actual = second.nextAttemptAt) - firstDeadline)
        scheduler.stop()
    }

    /** Verifies a backoff moved by jitter stays within that fraction of the retry delay, and never goes past the maximum retry delay. */
    @Test
    fun retryBackoffJitterStaysWithinItsFractionAndTheMaximum() = runUnitTest {
        val delay = ClientConfigs.value.schedulerRetryDelay
        ClientConfigs.set { it.copy(schedulerRetryJitter = 0.2, schedulerMaxRetryDelay = delay) }
        val jobStore = LocalJobStore()
        val jobFactory = SequencedJobFactory(results = listOf(JobResult.Retry, JobResult.Success))
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)
        val queuedAt = now()

        scheduler.queue(job = job)
        scheduler.start()
        val deferred = jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.attempt == 1 && it.nextAttemptAt != null } }.first { it.uuid == job.uuid }
        val wait = assertNotNull(actual = deferred.nextAttemptAt) - queuedAt
        scheduler.stop()

        assertTrue(actual = wait in (delay * 0.8).toLong().milliseconds..delay.milliseconds)
    }

    /** Verifies a newer job in a chain waits for an older one deferred behind its backoff instead of overtaking it. */
    @Test
    fun deferredJobHoldsBackNewerJobsInItsChain() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = FakeJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val entityUuid = uuid()
        val deferred = Job(userUuid = Uuid.NIL, entityUuid = entityUuid, entityType = EntityType.TASK, type = Job.Type.POST, attempt = 1, nextAttemptAt = now() + ClientConfigs.value.schedulerRetryDelay.milliseconds)
        val newer = Job(userUuid = Uuid.NIL, utc = deferred.utc + 1.milliseconds, entityUuid = entityUuid, entityType = EntityType.TASK, type = Job.Type.POST)

        jobStore.upsertJob(job = deferred)
        jobStore.upsertJob(job = newer)
        scheduler.start()
        jobStore.jobs.first { jobs -> jobs.all { it.state == Job.State.COMPLETE } }
        scheduler.stop()

        assertEquals(expected = listOf(deferred.uuid, newer.uuid), actual = jobFactory.resolvedJobs.map { it.uuid })
    }

    /** Verifies a newer global job waits for an older one deferred behind its backoff instead of overtaking it. */
    @Test
    fun deferredGlobalJobHoldsBackNewerGlobalJobs() = runUnitTest {
        val jobStore = LocalJobStore()
        val jobFactory = FakeJobFactory()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = jobFactory, clockService = FakeClockService())
        val deferred = Job(userUuid = Uuid.NIL, entityType = EntityType.TASK, type = Job.Type.GET, attempt = 1, nextAttemptAt = now() + ClientConfigs.value.schedulerRetryDelay.milliseconds)
        val newer = Job(userUuid = Uuid.NIL, utc = deferred.utc + 1.milliseconds, entityType = EntityType.TASK, type = Job.Type.GET)

        jobStore.upsertJob(job = deferred)
        jobStore.upsertJob(job = newer)
        scheduler.start()
        jobStore.jobs.first { jobs -> jobs.all { it.state == Job.State.COMPLETE } }
        scheduler.stop()

        assertEquals(expected = listOf(deferred.uuid, newer.uuid), actual = jobFactory.resolvedJobs.map { it.uuid })
    }

    /** Verifies a deadline beyond the backoff ceiling, which only a device clock change can produce, does not strand the job. */
    @Test
    fun deadlineBeyondTheCeilingIsTreatedAsDue() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())
        val stranded = now() + (ClientConfigs.value.schedulerMaxRetryDelay * 10).milliseconds
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET, attempt = 1, nextAttemptAt = stranded)

        jobStore.upsertJob(job = job)
        scheduler.start()
        jobStore.jobs.first { jobs -> jobs.any { it.uuid == job.uuid && it.state == Job.State.COMPLETE } }
        scheduler.stop()

        assertTrue(actual = now() < stranded, message = "the job waited out a deadline it should have ignored")
    }

    /** Verifies that the active entity UUIDs come from the job store, and that a job store failure is thrown rather than reported as no active entities. */
    @Test
    fun getActiveEntityUuids() = runUnitTest {
        val jobStore = LocalJobStore()
        val scheduler = JobScheduler(jobStore = jobStore, jobFactory = FakeJobFactory(), clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityUuid = uuid(), entityType = EntityType.TASK, type = Job.Type.POST)
        jobStore.upsertJob(job = job)

        assertEquals(expected = setOf(job.entityUuid), actual = scheduler.getActiveEntityUuids(entityType = EntityType.TASK))
        assertFailsWith<IllegalStateException> {
            JobScheduler(jobStore = ThrowingJobStore(), jobFactory = FakeJobFactory(), clockService = FakeClockService()).getActiveEntityUuids(entityType = EntityType.TASK)
        }
    }

    /** Verifies a job store failure while updating a job's state is swallowed, leaving the job pending, while the job still runs. */
    @Test
    fun jobStateUpdateFailuresAreSwallowed() = runUnitTest {
        val jobStore = LocalJobStore()
        val failingStore = object: JobStore by jobStore {
            override suspend fun updateJobStateAndAttempt(job: Job): Boolean = throw IllegalStateException("boom")
        }
        val resolved = CompletableDeferred<Job>()
        val jobFactory = object: JobFactory {
            override fun resolve(job: Job): suspend () -> JobResult = {
                resolved.complete(value = job)
                JobResult.Success
            }
        }
        val scheduler = JobScheduler(jobStore = failingStore, jobFactory = jobFactory, clockService = FakeClockService())
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.CLIENT_FLAG, type = Job.Type.GET)

        scheduler.queue(job = job)
        scheduler.start()
        assertEquals(expected = job.uuid, actual = resolved.await().uuid)
        scheduler.stop()

        assertEquals(expected = Job.State.PENDING, actual = jobStore.jobs.value.first { it.uuid == job.uuid }.state)
    }
}
