package com.app.builder.data.storage

import kotlinx.coroutines.flow.Flow

/** Supplies the storage key of the current user: their UUID, or an empty key for the guest. */
interface CurrentUserKey {

    /** The key of the current user read without suspending, empty until the source has been read. */
    val cachedKey: String

    /**
     * Follows the key of the current user, reading the source first.
     *
     * @return A flow of the key, emitting the current one on collection and every change after.
     */
    suspend fun key(): Flow<String>
}
