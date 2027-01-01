package com.app.builder.domain.usecase.file

import java.io.File
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.util.cio.readChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.discard
import io.ktor.utils.io.readAvailable
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.security.hash
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.FileTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.file.FileStorage
import com.app.builder.domain.usecase.Outcome

/**
 * Gateway implementation for file use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property fileStorage The storage holding the content of files.
 */
class FileGateway(
    private val database: R2dbcDatabase,
    private val fileStorage: FileStorage
): FileUseCases {

    override suspend fun getFiles(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<FileMetadata>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            FileTable
                .getPage(
                    lastSyncUtc = lastSyncUtc,
                    cursorUtc = cursorUtc,
                    cursorUuid = cursorUuid,
                    pageSize = pageSize,
                    where = userUuid?.let { (FileTable.userUuid eq it) or (FileTable.public eq true) }
                )
                .map { it.toFileMetadata() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get files since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getFile(uuid: Uuid): Outcome<FileMetadata> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            FileTable
                .getRow(uuid = uuid)
                ?.toFileMetadata()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get file $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertFile(file: FileMetadata, content: ByteReadChannel?): Outcome<FileMetadata> = withContext(context = Dispatcher.IO) {
        val stored = when (val outcome = getFile(uuid = file.uuid)) {
            is Outcome.Success -> outcome.data
            Outcome.NotFound -> null
            is Outcome.Failure -> return@withContext outcome
        }
        val sameContent = stored != null && stored.checksum == file.checksum
        val size = if (sameContent) stored.size else null
        if (size == null && content != null) return@withContext upsertFileWithContent(file = file, content = content, replaces = stored?.size != null)

        content?.discard()
        if (!sameContent && file.deletedAt == null) {
            Telemetry.error(tag = TAG, message = "The content of file ${file.uuid} is missing")
            return@withContext Outcome.Invalid
        }
        database.safeTransaction {
            upsertRow(file = file.copy(size = size), keepSize = sameContent)
        }.fold(
            onSuccess = { Outcome.Success(data = file.copy(size = size)) },
            onFailure = {
                Telemetry.error(tag = TAG, message = "Unable to upsert file ${file.uuid}", throwable = it)
                Outcome.Error
            }
        )
    }

    override suspend fun readFile(uuid: Uuid): Outcome<ByteReadChannel> = withContext(context = Dispatcher.IO) {
        runSuspendCatching {
            fileStorage.read(uuid = uuid)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to read the content of file $uuid", throwable = it)
            return@withContext Outcome.Error
        }?.let { Outcome.Success(data = it) } ?: Outcome.NotFound
    }

    /**
     * Saves a file and its content. The content is received in a temporary file, and goes to the [fileStorage] only once it matches the checksum of [file].
     *
     * @param file The file.
     * @param content The content of the file.
     * @param replaces Whether the file already has another content, which is kept when this one can't be saved.
     * @return The outcome of [upsertFile].
     */
    private suspend fun upsertFileWithContent(file: FileMetadata, content: ByteReadChannel, replaces: Boolean): Outcome<FileMetadata> {
        var temporary: File? = null
        try {
            val [received, checksum] = runSuspendCatching {
                val destination = File.createTempFile("upload", null).also { temporary = it }
                hash(content = content) { it.copyTo(file = destination) to destination }
            }.getOrElse {
                // The body limit of the server fails the read of a request that is too large
                if (it is PayloadTooLargeException) return Outcome.TooLarge
                Telemetry.error(tag = TAG, message = "Unable to receive the content of file ${file.uuid}", throwable = it)
                return Outcome.Error
            }
            val [size, source] = received
            if (size == null) {
                Telemetry.error(tag = TAG, message = "The content of file ${file.uuid} is too large")
                return Outcome.TooLarge
            }
            if (checksum != file.checksum) {
                Telemetry.error(tag = TAG, message = "The content of file ${file.uuid} does not match its checksum")
                return Outcome.Invalid
            }

            val saved = file.copy(size = size)
            return database.safeTransaction {
                upsertRow(file = saved, keepSize = false)
                val channel = source.readChannel()
                try {
                    if (fileStorage.write(uuid = file.uuid, content = channel) != size) error(message = "The content was not stored")
                } finally {
                    channel.cancel()
                }
            }.fold(
                onSuccess = { Outcome.Success(data = saved) },
                onFailure = {
                    Telemetry.error(tag = TAG, message = "Unable to save file ${file.uuid} with its content", throwable = it)
                    if (!replaces) deleteContent(uuid = file.uuid)
                    Outcome.Error
                }
            )
        } finally {
            temporary?.delete()
        }
    }

    /**
     * Writes this content to [file], up to [ServerConfigs.maxFileSize].
     *
     * @receiver The content.
     * @param file The file to write to.
     * @return The size of the content, in bytes, or `null` when it is bigger, which stops the writing.
     */
    private suspend fun ByteReadChannel.copyTo(file: File): Long? = file.outputStream().use { stream ->
        val limit = ServerConfigs.value.maxFileSize
        val buffer = ByteArray(size = BUFFER_SIZE)
        var size = 0L
        var count = readAvailable(buffer = buffer)
        while (count >= 0) {
            size += count
            if (size > limit) return@use null
            stream.write(buffer, 0, count)
            count = readAvailable(buffer = buffer)
        }
        size
    }

    /**
     * Inserts or updates the row of a file. Must run inside a transaction.
     *
     * @param file The file.
     * @param keepSize Whether an existing row keeps its size, rather than taking the one of [file].
     */
    private suspend fun upsertRow(file: FileMetadata, keepSize: Boolean) {
        FileTable.upsertStamped(
            uuid = file.uuid,
            createdAt = file.createdAt,
            modifiedAt = file.modifiedAt,
            deletedAt = file.deletedAt,
            onUpdateExclude = if (keepSize) listOf(FileTable.createdAt, FileTable.size) else listOf(FileTable.createdAt)
        ) {
            it[FileTable.name] = file.name
            it[FileTable.contentType] = file.contentType
            it[FileTable.checksum] = file.checksum
            it[FileTable.size] = file.size
            it[FileTable.public] = file.public
            it[FileTable.userUuid] = file.userUuid
        }
    }

    /**
     * Deletes the content of a file from the [fileStorage].
     *
     * @param uuid The file's unique identifier.
     */
    private suspend fun deleteContent(uuid: Uuid) {
        runSuspendCatching {
            fileStorage.delete(uuid = uuid)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to delete the content of file $uuid", throwable = it)
        }
    }

    /**
     * Maps a database row to a [FileMetadata] domain model.
     *
     * @receiver A row from the [FileTable].
     * @return The mapped [FileMetadata].
     */
    private fun ResultRow.toFileMetadata(): FileMetadata = FileMetadata(
        uuid = this[FileTable.uuid],
        modifiedAt = this[FileTable.modifiedAt],
        createdAt = this[FileTable.createdAt],
        receivedAt = this[FileTable.receivedAt],
        deletedAt = this[FileTable.deletedAt],
        name = this[FileTable.name],
        contentType = this[FileTable.contentType],
        checksum = this[FileTable.checksum],
        size = this[FileTable.size],
        public = this[FileTable.public],
        userUuid = this[FileTable.userUuid]
    )

    companion object {
        private const val TAG = "FileGateway"
        /** The size, in bytes, of the chunks a content is received in. */
        private const val BUFFER_SIZE = 64 * 1024
    }
}
