package com.app.builder.data.storage

/** An index of storage files. Each file is registered as it is created, so [all] holds every one of them. */
abstract class FileIndex {

    /** Every file in this index. */
    val all: List<StorageFile<*>>
        field = mutableListOf<StorageFile<*>>()

    /**
     * Registers a file in [all].
     *
     * @param file The file to register.
     * @return The [file].
     */
    protected fun <F: StorageFile<*>> register(file: F): F = file.also { all += it }
}
