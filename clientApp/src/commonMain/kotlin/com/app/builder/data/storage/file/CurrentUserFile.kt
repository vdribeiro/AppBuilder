package com.app.builder.data.storage.file

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.data.storage.CurrentUserKey
import com.app.builder.data.storage.StorageFile

/** The UUID of the user currently authenticated on this device, absent for the guest, and the source of the key of the current user. */
class CurrentUserFile: StorageFile<String>(path = "current_user"), CurrentUserKey {
    override val serializer: KSerializer<String> = String.serializer()

    override val cachedKey: String get() = cacheFlow.value.orEmpty()

    override suspend fun key(): Flow<String> = withContext(context = Dispatcher.IO) {
        cache().map { it.orEmpty() }
    }
}
