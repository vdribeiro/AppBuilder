package com.app.builder.domain.scheduler

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.data.database.asFlow
import com.app.builder.domain.EntityType
import database.AppDatabase

/**
 * [JobStore] implementation backed by the local database.
 *
 * @param database The SQLite database instance for job persistence.
 */
class JobSchedulerStore(database: AppDatabase): JobStore {

    /** The generated queries used to read and write job rows in the local database. */
    private val jobDao = database.jobQueries

    override fun observePendingJobs(): Flow<List<Job>> =
        jobDao.getJobsByState(states = listOf(Job.State.PENDING))
            .asFlow { it.toJob() }
            .flowOn(context = Dispatcher.IO)

    override fun observeActiveJobs(): Flow<List<Job>> =
        jobDao.getJobsByState(states = listOf(Job.State.PENDING, Job.State.RUNNING))
            .asFlow { it.toJob() }
            .flowOn(context = Dispatcher.IO)

    override fun observeJobsOfUser(userUuid: Uuid, states: Set<Job.State>): Flow<List<Job>> =
        jobDao.getJobsOfUserByState(userUuid = userUuid, states = states)
            .asFlow { it.toJob() }
            .flowOn(context = Dispatcher.IO)

    override suspend fun upsertJob(job: Job): Boolean = withContext(context = Dispatcher.IO) {
        jobDao.upsertJob(Job = job.toJobSchema()) > 0
    }

    override suspend fun cancelPendingJobs(job: Job): Boolean = withContext(context = Dispatcher.IO) {
        jobDao.updateJobs(
            userUuid = job.userUuid,
            entityUuid = job.entityUuid,
            entityType = job.entityType,
            type = job.type,
            oldState = Job.State.PENDING,
            newState = Job.State.CANCELED,
        ) > 0
    }

    override suspend fun getDuplicateJobsCount(job: Job): Long = withContext(context = Dispatcher.IO) {
        jobDao.getDuplicateJobsCount(
            userUuid = job.userUuid,
            entityUuid = job.entityUuid,
            entityType = job.entityType,
            type = job.type,
            state = Job.State.PENDING,
        ).awaitAsOneOrNull() ?: 0L
    }

    override suspend fun resetZombieJobs(): Long = withContext(context = Dispatcher.IO) {
        jobDao.resetJobsState(oldState = Job.State.RUNNING, newState = Job.State.PENDING)
    }

    override suspend fun purgeFinishedJobs(): Long = withContext(context = Dispatcher.IO) {
        jobDao.deleteJobsByState(states = listOf(Job.State.COMPLETE, Job.State.CANCELED))
    }

    override suspend fun updateJobStateAndAttempt(job: Job): Boolean = withContext(context = Dispatcher.IO) {
        jobDao.updateJobStateAndAttempt(uuid = job.uuid, state = job.state, attempt = job.attempt, nextAttemptAt = job.nextAttemptAt) > 0
    }

    override suspend fun getActiveEntityUuids(entityType: EntityType): Set<Uuid> = withContext(context = Dispatcher.IO) {
        jobDao.getEntityUuidsByState(entityType = entityType, states = listOf(Job.State.PENDING, Job.State.RUNNING)).awaitAsList().toSet()
    }
}
