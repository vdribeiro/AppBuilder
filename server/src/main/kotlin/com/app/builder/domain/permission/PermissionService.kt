package com.app.builder.domain.permission

import kotlin.uuid.Uuid
import com.app.builder.domain.usecase.Outcome

/** Permissions service that manages user authorization state. */
interface PermissionService {

    /** Stops listening the instance signal. */
    suspend fun stop()

    /** Starts listening the instance signal. */
    fun start()

    /**
     * Sets the authorization state of the user.
     *
     * @param userUuid The user to update.
     * @param access The new authorization state, or null to drop the user from the cache.
     */
    suspend fun set(userUuid: Uuid, access: UserAccess?)

    /**
     * Returns the authorization state for the given [userUuid].
     *
     * @param userUuid The user to look up.
     * @return [Outcome.Success] with the [UserAccess], [Outcome.Rejected] if the user has no account, or [Outcome.Error] if the account could not be loaded.
     */
    suspend fun get(userUuid: Uuid): Outcome<UserAccess>
}
