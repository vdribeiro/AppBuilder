package com.app.builder.domain.scheduler

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.app.builder.domain.EntityType

/** Implementation of [JobStore] that stores jobs in memory. */
class LocalJobStore: JobStore {

    /** Backing state for [jobs]. */
    private val _jobs = MutableStateFlow<List<Job>>(value = emptyList())
    /** The current list of jobs held by this in-memory store. */
    val jobs = _jobs.asStateFlow()

    override fun observePendingJobs(): Flow<List<Job>> = _jobs.map { jobs -> jobs.filter { it.state == Job.State.PENDING } }.distinctUntilChanged()

    override fun observeActiveJobs(): Flow<List<Job>> = _jobs.map { jobs -> jobs.filter { it.state == Job.State.PENDING || it.state == Job.State.RUNNING } }.distinctUntilChanged()

    override fun observeJobsOfUser(userUuid: Uuid, states: Set<Job.State>): Flow<List<Job>> =
        _jobs.map { jobs -> jobs.filter { it.userUuid == userUuid && it.state in states }.sortedBy { it.utc } }.distinctUntilChanged()

    override suspend fun upsertJob(job: Job): Boolean {
        _jobs.value = _jobs.value.filterNot { it.uuid == job.uuid } + job
        return true
    }

    override suspend fun cancelPendingJobs(job: Job): Boolean {
        _jobs.value = _jobs.value.map {
            if (it.userUuid == job.userUuid && it.entityUuid == job.entityUuid && it.entityType == job.entityType && it.type == job.type && it.state == Job.State.PENDING) {
                it.copy(state = Job.State.CANCELED)
            } else it
        }
        return true
    }

    override suspend fun getDuplicateJobsCount(job: Job): Long = _jobs.value.count {
        it.userUuid == job.userUuid && it.entityUuid == job.entityUuid && it.entityType == job.entityType && it.type == job.type && it.state == Job.State.PENDING
    }.toLong()

    override suspend fun resetZombieJobs(): Long {
        val runningJobs = _jobs.value.filter { it.state == Job.State.RUNNING }
        _jobs.value = _jobs.value.map { if (it.state == Job.State.RUNNING) it.copy(state = Job.State.PENDING) else it }
        return runningJobs.size.toLong()
    }

    override suspend fun purgeFinishedJobs(): Long {
        val finished = _jobs.value.filter { it.state == Job.State.COMPLETE || it.state == Job.State.CANCELED }
        _jobs.value -= finished.toSet()
        return finished.size.toLong()
    }

    override suspend fun updateJobStateAndAttempt(job: Job): Boolean {
        _jobs.value = _jobs.value.map { if (it.uuid == job.uuid) it.copy(state = job.state, attempt = job.attempt, nextAttemptAt = job.nextAttemptAt) else it }
        return true
    }

    override suspend fun getActiveEntityUuids(entityType: EntityType): Set<Uuid> = _jobs.value
        .filter { it.entityType == entityType && (it.state == Job.State.PENDING || it.state == Job.State.RUNNING) }
        .mapNotNull { it.entityUuid }
        .toSet()
}
