package com.app.builder.domain.gateway.file

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.data.storage.PickedFile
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

    /**
     * Adds a file picked on the device as a private file of the current user, keeping a copy of its content until it is uploaded.
     *
     * @param file The picked file.
     * @return The [AddFileResult].
     */
    suspend fun addFile(file: PickedFile): AddFileResult

    /**
     * Checks whether the content of a file can be read: it is uploaded, or this device still holds it, and the file is not deleted.
     *
     * @param file The file.
     * @return `true` if [getContent] has a content to get.
     */
    suspend fun hasContent(file: FileMetadata): Boolean

    /**
     * Gets the content of a file into the cache directory, downloading it unless the device already holds it.
     *
     * @param file The file.
     * @return The path of the content, whose last segment is the name of the file, or `null` when it could not be downloaded or does not match the checksum of the file.
     */
    suspend fun getContent(file: FileMetadata): String?
}
