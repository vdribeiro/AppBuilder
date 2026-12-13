package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import com.app.builder.core.config.ServerFlags
import com.app.builder.data.storage.StorageFile

/** Server feature flags. */
class ServerFlagsFile: StorageFile<ServerFlags>(path = "server_flags", cache = false) {
    override val serializer: KSerializer<ServerFlags> = ServerFlags.serializer()
}
