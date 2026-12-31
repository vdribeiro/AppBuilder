package com.app.builder.domain.gateway.file

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.file.FileMetadata

/** Defines the business workflows for files. */
interface FileUseCases {

    /** Enqueues files synchronization. */
    suspend fun syncFiles()

    /**
     * Observes the list of files.
     *
     * @return [Flow] emitting the current list of [FileMetadata] objects.
     */
    fun observeFiles(): Flow<List<FileMetadata>>

    /**
     * Observes a specific file by its unique identifier.
     *
     * @param uuid The unique identifier of the file to observe.
     * @return [Flow] emitting the [FileMetadata] if found, or null if it does not exist.
     */
    fun observeFile(uuid: Uuid): Flow<FileMetadata?>

    /**
     * Inserts a new file or updates an existing one.
     *
     * @param file The [FileMetadata] to be inserted or updated.
     */
    suspend fun upsertFile(file: FileMetadata)
}
