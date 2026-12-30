package com.app.builder.domain.usecase.file

import kotlin.time.Instant
import kotlin.uuid.Uuid
import io.ktor.utils.io.ByteReadChannel
import com.app.builder.core.config.ServerConfigs
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.usecase.Outcome

/** Defines the business workflows for managing files. */
interface FileUseCases {

    /**
     * Gets a page of the metadata of files updated after the given timestamp, newest first.
     *
     * @param userUuid When set, only the files owned by this user and the public files are returned. `null` returns every file.
     * @param lastSyncUtc The fixed lower bound below which results are already synced.
     * @param cursorUtc The `receivedAt` of the last file consumed in the previous page, for descending cursor continuation.
     * @param cursorUuid The UUID of the last file consumed in the previous page, tie-breaking [cursorUtc].
     * @param pageSize The maximum number of entries to return, clamped to [ServerConfigs.maxPageSize].
     * @return [Outcome.Success] with the [FileMetadata] objects, or [Outcome.Error] when the operation failed.
     */
    suspend fun getFiles(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<FileMetadata>>

    /**
     * Gets the metadata of a single file by UUID.
     *
     * @param uuid The file's unique identifier.
     * @return [Outcome.Success] with the [FileMetadata], [Outcome.NotFound] when it does not exist, or [Outcome.Error] when the operation failed.
     */
    suspend fun getFile(uuid: Uuid): Outcome<FileMetadata>

    /**
     * Inserts the metadata of a new file or updates that of an existing one. The stored size is kept while the checksum stays the same, and removed when it changes. A new file has none.
     *
     * @param file The [FileMetadata] to be inserted or updated.
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the operation failed.
     */
    suspend fun upsertFile(file: FileMetadata): Outcome<Unit>

    /**
     * Stores the [content] of a file and sets the size in its metadata. The content must match the checksum in the metadata, and is deleted when it does not.
     * A file whose content is already stored keeps it, and [content] is not stored.
     *
     * @param uuid The file's unique identifier.
     * @param content The content of the file.
     * @return [Outcome.Success] with the updated [FileMetadata], [Outcome.Invalid] when the content does not match the checksum, [Outcome.Conflict] when the checksum changed during the upload,
     * [Outcome.NotFound] when the file does not exist, or [Outcome.Error] when the operation failed.
     */
    suspend fun uploadContent(uuid: Uuid, content: ByteReadChannel): Outcome<FileMetadata>

    /**
     * Reads the content of a file by UUID.
     *
     * @param uuid The file's unique identifier.
     * @return [Outcome.Success] with the content, [Outcome.NotFound] when there is none, or [Outcome.Error] when the operation failed.
     */
    suspend fun readFile(uuid: Uuid): Outcome<ByteReadChannel>
}
