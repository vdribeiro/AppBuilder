package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import com.app.builder.core.config.ClientConfigs
import com.app.builder.data.storage.StorageFile

/** Client configs. */
class ClientConfigsFile: StorageFile<ClientConfigs>(path = "client_configs", cache = false) {
    override val serializer: KSerializer<ClientConfigs> = ClientConfigs.serializer()
}
