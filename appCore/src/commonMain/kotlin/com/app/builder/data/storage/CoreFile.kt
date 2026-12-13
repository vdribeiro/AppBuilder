package com.app.builder.data.storage

import com.app.builder.data.storage.file.DeviceFile

/** The index of every file in this module. Each file is registered as it is created, so [all] holds every one of them. */
object CoreFile {

    /** Every file in this module. */
    val all: List<StorageFile<*>>
        field = mutableListOf<StorageFile<*>>()

    /** Device scoped identity, clock bookkeeping and app language. */
    val device: DeviceFile = register(file = DeviceFile())

    /**
     * Registers a file in [all].
     *
     * @param file The file to register.
     * @return The [file].
     */
    private fun <F: StorageFile<*>> register(file: F): F = file.also { all += it }
}
