package com.app.builder.domain.gateway.job

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.domain.account.Account
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.Scheduler

/**
 * Gateway implementation to follow the background jobs of the current user.
 *
 * @property currentAccount The account of the current user.
 * @property scheduler The job scheduler for background tasks.
 */
class JobGateway(
    private val currentAccount: StateFlow<Account>,
    private val scheduler: Scheduler,
): JobUseCases {

    /** The states of the jobs that are shown. */
    private val shownStates = setOf(Job.State.PENDING, Job.State.RUNNING, Job.State.FAILED)

    override fun observeJobs(): Flow<List<Job>> =
        currentAccount.map { it.userUuid }
            .distinctUntilChanged()
            .flatMapLatest { userUuid -> scheduler.observeJobsOfUser(userUuid = userUuid, states = shownStates) }
            .map { jobs -> jobs.filter { it.type != Job.Type.GET } }
            .flowOn(context = Dispatcher.Default)

    override suspend fun retryJob(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        val job = getFailedJob(uuid = uuid) ?: return@withContext
        scheduler.retry(job = job)
        Unit
    }

    override suspend fun discardJob(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        val job = getFailedJob(uuid = uuid) ?: return@withContext
        scheduler.discard(job = job)
        Unit
    }

    /**
     * Gets a [Job.State.FAILED] job of the current user.
     *
     * @param uuid The UUID of the job.
     * @return The job, or `null` when the current user has no failed job with this UUID.
     */
    private suspend fun getFailedJob(uuid: Uuid): Job? =
        scheduler.observeJobsOfUser(
            userUuid = currentAccount.value.userUuid,
            states = setOf(Job.State.FAILED)
        ).first().firstOrNull { it.uuid == uuid }
}
