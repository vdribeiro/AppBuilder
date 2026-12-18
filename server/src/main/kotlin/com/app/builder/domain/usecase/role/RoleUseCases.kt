package com.app.builder.domain.usecase.role

import kotlin.time.Instant
import kotlin.uuid.Uuid
import com.app.builder.core.config.ServerConfigs
import com.app.builder.domain.role.Role
import com.app.builder.domain.usecase.Outcome

/** Defines the business workflows for managing roles. */
interface RoleUseCases {

    /**
     * Gets a page of roles updated after the given timestamp, newest first.
     *
     * @param lastSyncUtc The fixed lower bound below which results are already synced.
     * @param cursorUtc The `receivedAt` of the last role consumed in the previous page, for descending cursor continuation.
     * @param cursorUuid The UUID of the last role consumed in the previous page, tie-breaking [cursorUtc].
     * @param pageSize The maximum number of entries to return, clamped to [ServerConfigs.maxPageSize].
     * @return [Outcome.Success] with the [Role] objects, or [Outcome.Error] when the operation failed.
     */
    suspend fun getRoles(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Role>>

    /**
     * Gets a single role by UUID.
     *
     * @param uuid The role's unique identifier.
     * @return [Outcome.Success] with the [Role], [Outcome.NotFound] when it does not exist, or [Outcome.Error] when the operation failed.
     */
    suspend fun getRole(uuid: Uuid): Outcome<Role>

    /**
     * Inserts a new role or updates an existing one.
     *
     * @param role The [Role] to be inserted or updated.
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the operation failed.
     */
    suspend fun upsertRole(role: Role): Outcome<Unit>
}
