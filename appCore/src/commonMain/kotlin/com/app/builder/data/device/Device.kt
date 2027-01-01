package com.app.builder.data.device

import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.security.toUuid
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.CoreFile
import com.app.builder.data.storage.file.DeviceInfoFile

/**
 * Retrieves the device UUID from local storage.
 * If a UUID is not currently present, a new one is generated, safely persisted to storage, and then returned.
 *
 * @return The unique device identifier.
 */
suspend fun getDeviceUuid(): Uuid = withContext(context = Dispatcher.Default) {
    CoreFile.deviceInfo.cache().value.orEmpty()[DeviceInfoFile.Key.UUID]?.toUuid()?.let { return@withContext it }
    uuid().also { uuid -> CoreFile.deviceInfo.save { it.orEmpty().plus(pair = (DeviceInfoFile.Key.UUID to uuid.toString())) } }
}
