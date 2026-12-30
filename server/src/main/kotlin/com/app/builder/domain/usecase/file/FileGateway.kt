package com.app.builder.domain.usecase.file

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.update
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.discard
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.locale.now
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
import com.app.builder.domain.usecase.toOutcome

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

    override suspend fun upsertFile(file: FileMetadata): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            val checksumChanged = FileTable.getRow(uuid = file.uuid)?.let { it[FileTable.checksum] != file.checksum } == true
            FileTable.upsertStamped(
                uuid = file.uuid,
                createdAt = file.createdAt,
                modifiedAt = file.modifiedAt,
                deletedAt = file.deletedAt,
                onUpdateExclude = if (checksumChanged) listOf(FileTable.createdAt) else listOf(FileTable.createdAt, FileTable.size)
            ) {
                it[FileTable.name] = file.name
                it[FileTable.contentType] = file.contentType
                it[FileTable.checksum] = file.checksum
                it[FileTable.size] = null
                it[FileTable.public] = file.public
                it[FileTable.userUuid] = file.userUuid
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert file ${file.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()
    }

    override suspend fun uploadContent(uuid: Uuid, content: ByteReadChannel): Outcome<FileMetadata> = withContext(context = Dispatcher.IO) {
        val file = when (val outcome = getFile(uuid = uuid)) {
            is Outcome.Success -> outcome.data
            is Outcome.Failure -> return@withContext outcome
        }
        if (file.size != null) {
            content.discard()
            return@withContext Outcome.Success(data = file)
        }

        val [size, checksum] = runSuspendCatching {
            hash(content = content) { fileStorage.write(uuid = uuid, content = it) }
        }.getOrElse {
            if (it is PayloadTooLargeException) throw it
            Telemetry.error(tag = TAG, message = "Unable to store the content of file $uuid", throwable = it)
            return@withContext Outcome.Error
        }
        if (size == null) {
            Telemetry.error(tag = TAG, message = "Unable to store the content of file $uuid")
            return@withContext Outcome.Error
        }
        if (checksum != file.checksum) {
            deleteContent(uuid = uuid)
            return@withContext Outcome.Invalid
        }

        val outcome: Outcome<FileMetadata> = database.safeTransaction {
            val updated = FileTable.update(where = { (FileTable.uuid eq uuid) and (FileTable.checksum eq checksum) }) {
                it[FileTable.size] = size
                it[FileTable.receivedAt] = now()
            }
            val stored = FileTable
                .getRow(uuid = uuid)
                ?.toFileMetadata()
            when {
                stored == null -> Outcome.NotFound
                updated == 0 -> Outcome.Conflict
                else -> Outcome.Success(data = stored)
            }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to update the size of file $uuid", throwable = it)
            Outcome.Error
        }
        if (outcome == Outcome.NotFound || outcome == Outcome.Conflict) deleteContent(uuid = uuid)
        outcome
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
     * Deletes the content of a file from the [fileStorage], and the size from its metadata.
     *
     * @param uuid The file's unique identifier.
     */
    private suspend fun deleteContent(uuid: Uuid) {
        database.safeTransaction {
            FileTable.update(where = { (FileTable.uuid eq uuid) and FileTable.size.isNotNull() }) {
                it[FileTable.size] = null
                it[FileTable.receivedAt] = now()
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to remove the size of file $uuid", throwable = it)
        }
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
    }
}
