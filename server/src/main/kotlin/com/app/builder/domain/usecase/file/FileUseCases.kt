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
     * Inserts a new file or updates an existing one, with its [content] when it is new or changed.
     * The content is checked against the checksum of the file before it is stored, so a wrong one changes nothing. It is ignored when content with the same checksum is already stored.
     *
     * @param file The [FileMetadata] to be inserted or updated. Its size is ignored.
     * @param content The content of the file, or `null` when only the metadata changes.
     * @return [Outcome.Success] with the file and the size of its stored content, [Outcome.Invalid] when the content does not match the checksum, or is missing for a file that is new or has another checksum, unless the file is deleted,
     * [Outcome.TooLarge] when the content is bigger than [ServerConfigs.maxFileSize], or [Outcome.Error] when the operation failed.
     */
    suspend fun upsertFile(file: FileMetadata, content: ByteReadChannel? = null): Outcome<FileMetadata>

    /**
     * Reads the content of a file by UUID.
     *
     * @param uuid The file's unique identifier.
     * @return [Outcome.Success] with the content, [Outcome.NotFound] when there is none, or [Outcome.Error] when the operation failed.
     */
    suspend fun readFile(uuid: Uuid): Outcome<ByteReadChannel>
}
