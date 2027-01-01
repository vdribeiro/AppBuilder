package com.app.builder.data.storage

import com.app.builder.data.storage.file.DeviceInfoFile

/** The index of every file in this module. */
object CoreFile: FileIndex() {

    /** Device scoped identity, clock bookkeeping and app language. */
    val deviceInfo: DeviceInfoFile = register(file = DeviceInfoFile())
}
