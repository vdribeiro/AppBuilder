package com.app.builder.data.storage.file

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.data.storage.StorageFile
import com.app.builder.domain.notification.NotificationPreference

/** The notification preferences of each user, keyed by user UUID. */
class NotificationPreferencesFile: StorageFile<Map<String, List<NotificationPreference>>>(path = "notification_preferences") {
    override val serializer: KSerializer<Map<String, List<NotificationPreference>>> =
        MapSerializer(keySerializer = String.serializer(), valueSerializer = ListSerializer(elementSerializer = NotificationPreference.serializer()))

    /**
     * Saves notification preferences of a user, keeping for each entity type the preference made last.
     *
     * @param userUuid The UUID of the user.
     * @param preferences The preferences to save.
     * @return `true` if the file was saved, `false` otherwise.
     */
    suspend fun merge(userUuid: Uuid, preferences: List<NotificationPreference>): Boolean = withContext(context = Dispatcher.IO) {
        save { files ->
            val key = userUuid.toString()
            val merged = (files?.get(key = key).orEmpty() + preferences)
                .groupBy { it.entityType }
                .map { [_, choices] -> choices.maxBy { it.modifiedAt } }
            files.orEmpty() + (key to merged)
        }
    }

    /**
     * Follows the notification preferences of a user.
     *
     * @param userUuid The UUID of the user.
     * @return A flow of the preferences of the user, empty while there is none.
     */
    suspend fun observe(userUuid: Uuid): Flow<List<NotificationPreference>> = withContext(context = Dispatcher.IO) {
        cache().map { it?.get(key = userUuid.toString()).orEmpty() }
    }
}
