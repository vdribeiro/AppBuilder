package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.data.storage.StorageFile

/** Server related data like the selected address, absent while the app uses the one built into it. */
class ServerFile: StorageFile<String>(path = "server") {

    override val serializer: KSerializer<String> = String.serializer()
}
