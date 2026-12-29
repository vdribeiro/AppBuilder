package com.app.builder.data.storage

import com.app.builder.data.storage.file.DeviceFile
import com.app.builder.data.storage.file.ServerFile

/** The index of every file in this module. */
object CoreFile: FileIndex() {

    /** Device scoped identity, clock bookkeeping and app language. */
    val device: DeviceFile = register(file = DeviceFile())
    /** Server related data like the selected address. */
    val server: ServerFile = register(file = ServerFile())
}
