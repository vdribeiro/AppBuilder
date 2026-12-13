package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import com.app.builder.core.config.ServerConfigs
import com.app.builder.data.storage.StorageFile

/** Server configs. */
class ServerConfigsFile: StorageFile<ServerConfigs>(path = "server_configs", cache = false) {
    override val serializer: KSerializer<ServerConfigs> = ServerConfigs.serializer()
}
