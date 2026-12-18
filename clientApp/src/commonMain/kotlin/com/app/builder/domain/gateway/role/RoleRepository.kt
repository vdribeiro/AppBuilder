package com.app.builder.domain.gateway.role

import kotlin.uuid.Uuid
import com.app.builder.domain.role.Role
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult

/** Defines the repository for roles. */
interface RoleRepository {

    /** Enqueues roles synchronization. */
    suspend fun syncRoles()

    /**
     * Enqueues a role synchronization.
     *
     * @param uuid The unique identifier of the role to sync.
     */
    suspend fun syncRole(uuid: Uuid)

    /**
     * Attempts to fetch the latest roles from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncRoles(job: Job): JobResult

    /**
     * Attempts to fetch a role from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncRole(job: Job): JobResult

    /**
     * Inserts a new role or updates an existing one.
     *
     * @param role The [Role] to be inserted or updated.
     */
    suspend fun upsertRole(role: Role)

    /**
     * Executes the background job to upsert a role, handling synchronization with the remote server.
     *
     * @param job The persistent background [Job] responsible for the upsert execution.
     * @return The [JobResult].
     */
    suspend fun executeUpsertRole(job: Job): JobResult
}
