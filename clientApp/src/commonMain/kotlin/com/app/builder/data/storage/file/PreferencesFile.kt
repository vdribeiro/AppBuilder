package com.app.builder.data.storage.file

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.data.storage.CurrentUserKey
import com.app.builder.data.storage.StorageFile

/** User scoped preferences, the source of the key of the current user. */
class PreferencesFile: StorageFile<Map<PreferencesFile.Key, String>>(path = "preferences"), CurrentUserKey {

    @Serializable
    enum class Key {
        /** The UUID of the user currently authenticated on this device. */
        CURRENT_USER
    }

    override val serializer: KSerializer<Map<Key, String>> =
        MapSerializer(keySerializer = Key.serializer(), valueSerializer = String.serializer())

    override val cachedKey: String get() = cacheFlow.value.currentUserKey()

    override suspend fun key(): Flow<String> = cache().map { it.currentUserKey() }

    /**
     * Gets the key of the current user in a file kept for every user.
     *
     * @return The UUID of the current user, or an empty key for the guest.
     */
    private fun Map<Key, String>?.currentUserKey(): String = this?.get(key = Key.CURRENT_USER).orEmpty()
}
