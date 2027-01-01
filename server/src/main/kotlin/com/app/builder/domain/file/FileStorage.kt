package com.app.builder.domain.file

import kotlin.uuid.Uuid
import io.ktor.utils.io.ByteReadChannel

/** Stores the content of files. */
interface FileStorage {

    /**
     * Writes the content of the file with [uuid], replacing any previous content only once the new one is stored whole.
     *
     * @param uuid The file's unique identifier.
     * @param content The content to write.
     * @return The number of bytes written, or null when the content could not be stored and any previous one was kept.
     */
    suspend fun write(uuid: Uuid, content: ByteReadChannel): Long?

    /**
     * Reads the content of the file with [uuid].
     *
     * @param uuid The file's unique identifier.
     * @return The content, or null when there is none.
     */
    suspend fun read(uuid: Uuid): ByteReadChannel?

    /**
     * Deletes the content of the file with [uuid].
     *
     * @param uuid The file's unique identifier.
     * @return `true` when no content is left, including when there was none, or `false` when it could not be deleted.
     */
    suspend fun delete(uuid: Uuid): Boolean
}
