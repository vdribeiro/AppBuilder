package com.app.builder.domain.gateway.role

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.role.Role

/** Defines the business workflows for roles. */
interface RoleUseCases {

    /** Enqueues roles synchronization. */
    suspend fun syncRoles()

    /**
     * Observes the list of roles.
     *
     * @return [Flow] emitting the current list of [Role] objects.
     */
    fun observeRoles(): Flow<List<Role>>

    /**
     * Observes a specific application role by its unique identifier.
     *
     * @param uuid The unique identifier of the role to observe.
     * @return [Flow] emitting the [Role] if found, or null if it does not exist.
     */
    fun observeRole(uuid: Uuid): Flow<Role?>

    /**
     * Inserts a new role or updates an existing one.
     *
     * @param role The [Role] to be inserted or updated.
     */
    suspend fun upsertRole(role: Role)
}
