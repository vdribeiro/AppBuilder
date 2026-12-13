package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.storage.StorageFile

/** Client feature flags. */
class ClientFlagsFile: StorageFile<ClientFlags>(path = "client_flags", cache = false) {
    override val serializer: KSerializer<ClientFlags> = ClientFlags.serializer()
}
