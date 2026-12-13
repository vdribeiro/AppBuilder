package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.data.storage.StorageFile

/** User scoped preferences. */
class PreferencesFile: StorageFile<Map<PreferencesFile.Key, String>>(path = "preferences") {

    @Serializable
    enum class Key {
        /** The UUID of the user currently authenticated on this device. */
        CURRENT_USER
    }

    override val serializer: KSerializer<Map<Key, String>> =
        MapSerializer(keySerializer = Key.serializer(), valueSerializer = String.serializer())
}

/**
 * Gets the key of the current user in a file kept for every user.
 *
 * @return The UUID of the current user, or an empty key for the guest.
 */
internal fun Map<PreferencesFile.Key, String>?.currentUserKey(): String = this?.get(key = PreferencesFile.Key.CURRENT_USER).orEmpty()
