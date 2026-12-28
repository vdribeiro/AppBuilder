package com.app.builder.data.device

import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.security.toUuid
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.CoreFile
import com.app.builder.data.storage.file.DeviceFile

/**
 * Retrieves the device UUID from local storage.
 * If a UUID is not currently present, a new one is generated, safely persisted to storage, and then returned.
 *
 * @return The unique device identifier.
 */
suspend fun getDeviceUuid(): Uuid = withContext(context = Dispatcher.Default) {
    CoreFile.device.cache().value.orEmpty()[DeviceFile.Key.UUID]?.toUuid()?.let { return@withContext it }
    uuid().also { uuid -> CoreFile.device.save { it.orEmpty().plus(pair = (DeviceFile.Key.UUID to uuid.toString())) } }
}
