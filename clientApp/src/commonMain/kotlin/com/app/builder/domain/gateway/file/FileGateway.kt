package com.app.builder.domain.gateway.file

import kotlin.uuid.Uuid
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import io.ktor.utils.io.writeFully
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.platform.appCachePath
import com.app.builder.core.platform.appDataPath
import com.app.builder.core.security.hashContent
import com.app.builder.core.security.uuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.FileMetadataSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.URL
import com.app.builder.data.http.getContent
import com.app.builder.data.http.post
import com.app.builder.data.http.postContent
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.PickedFile
import com.app.builder.data.storage.copyContent
import com.app.builder.data.storage.deleteFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.data.storage.getContentSize
import com.app.builder.data.storage.readContent
import com.app.builder.data.storage.writeContent
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validateAnyPermission
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.gateway.account.validateWrite
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.deleteStaleRows
import com.app.builder.domain.scheduler.mergePage
import com.app.builder.domain.scheduler.postItem
import com.app.builder.domain.scheduler.queueGet
import com.app.builder.domain.scheduler.syncCollection
import com.app.builder.domain.scheduler.syncItem
import database.AppDatabase

/**
 * Gateway implementation for File Use Cases and Repository.
 * An account reads every file when [PermissionAction.READ] is granted in [PermissionScope.ALL], only the files its user owns and the public ones when it is granted in [PermissionScope.MINE], and none otherwise.
 * Creating, editing and deleting follow the same rule: an action granted in [PermissionScope.ALL] applies to every file, and one granted in [PermissionScope.MINE] only to the files the user of the account owns.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for file data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class FileGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): FileUseCases, FileRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the files table. */
    private val fileDao = database.fileMetadataQueries

    /** Whether the account can read every file, rather than only the ones its user owns and the public ones. */
    private val canReadFiles get() = account.hasPermission(permissionType = PermissionType.FILE, action = PermissionAction.READ)

    /** Whether the account can read the files its user owns and the public ones. */
    private val canReadOwnFiles get() = account.hasPermission(permissionType = PermissionType.FILE, action = PermissionAction.READ, scope = PermissionScope.MINE)

    override fun observeFiles(): Flow<List<FileMetadata>> = currentAccount.flatMapPermissions {
        if (!canReadOwnFiles) return@flatMapPermissions flowOf(value = emptyList())
        val query = when {
            canReadFiles -> fileDao.getFiles(mapper = ::FileMetadataSchema)
            else -> fileDao.getReadableFilesOfUser(userUuid = account.userUuid, mapper = ::FileMetadataSchema)
        }

        return@flatMapPermissions query
            .asFlow { it.toFileMetadata() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.FILE) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe files", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeFile(uuid: Uuid): Flow<FileMetadata?> = currentAccount.flatMapPermissions {
        if (!canReadOwnFiles) return@flatMapPermissions flowOf(value = null)

        return@flatMapPermissions fileDao.getFile(fileUuid = uuid)
            .asFlow { it.toFileMetadata() }
            .map { files -> files.firstOrNull()?.takeIf { canReadFiles || it.public || it.userUuid == account.userUuid } }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe file", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun upsertFile(file: FileMetadata) = withContext(context = Dispatcher.IO) {
        val stored = fileDao.getFilesByUuids(fileUuids = listOf(file.uuid)).awaitAsList().firstOrNull()
        val mine = file.userUuid == account.userUuid && (stored == null || stored.userUuid == account.userUuid)
        account.validateWrite(tag = TAG, permissionType = PermissionType.FILE, stored = stored != null, deleted = file.deletedAt != null, storedDeleted = stored?.deletedAt != null, mine = mine)?.let { return@withContext }

        database.safeTransaction {
            upsertFileInDatabase(file = file)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert file", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = file.uuid,
            entityType = EntityType.FILE,
            type = Job.Type.POST,
            payload = encode(value = file)
        )
        scheduler.queue(job = job)
    }

    override suspend fun addFile(file: PickedFile): AddFileResult = withContext(context = Dispatcher.IO) {
        account.validateWrite(tag = TAG, permissionType = PermissionType.FILE, stored = false, deleted = false, storedDeleted = false, mine = true)?.let { return@withContext AddFileResult.Failed }
        if (file.size.isTooLarge()) return@withContext AddFileResult.TooLarge

        val uuid = uuid()
        val path = getUploadPath(uuid = uuid)
        var added = false
        try {
            if (!file.copyTo(path = path)) return@withContext AddFileResult.Failed
            if (getContentSize(path = path).isTooLarge()) return@withContext AddFileResult.TooLarge
            val checksum = hashContent(path = path) ?: return@withContext AddFileResult.Failed
            upsertFile(file = file.toFileMetadata(uuid = uuid, checksum = checksum, userUuid = account.userUuid))
            added = true
            AddFileResult.Added(uuid = uuid)
        } finally {
            if (!added) withContext(context = NonCancellable) { deleteFile(path = path) }
        }
    }

    override suspend fun hasContent(file: FileMetadata): Boolean = withContext(context = Dispatcher.IO) {
        file.deletedAt == null && (file.size != null || getContentSize(path = getUploadPath(uuid = file.uuid)) != null)
    }

    override suspend fun getContent(file: FileMetadata): String? = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.FILE, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext null }

        val path = "$appCachePath/files/${file.uuid}/${file.name.toFileName()}"
        if (getContentSize(path = path) != null && hashContent(path = path) == file.checksum) return@withContext path

        val uploadPath = getUploadPath(uuid = file.uuid)
        val saved = when {
            getContentSize(path = uploadPath) != null -> copyContent(source = uploadPath, destination = path)
            else -> downloadContent(uuid = file.uuid, path = path)
        }
        if (!saved) return@withContext null
        if (hashContent(path = path) != file.checksum) {
            Telemetry.error(tag = TAG, message = "The content of file ${file.uuid} does not match its checksum")
            deleteFile(path = path)
            return@withContext null
        }
        path
    }

    override suspend fun syncFiles() = withContext(context = Dispatcher.IO) {
        if (!canReadOwnFiles) return@withContext

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.FILE)
    }

    override suspend fun syncFile(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        if (!canReadOwnFiles) return@withContext

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.FILE, entityUuid = uuid)
    }

    override suspend fun executeSyncFiles(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.FILE, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<FileMetadata>(
            tag = TAG,
            name = "files",
            job = job,
            database = database,
            url = URL.Files,
            lastSyncKey = if (canReadFiles) SyncFile.Key.FILES_LAST_SYNC_UTC else SyncFile.Key.OWN_FILES_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeUnless { canReadFiles },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncFilesInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.FILE,
                    receivedUuids = receivedUuids,
                    getDeleted = { fileDao.getDeletedFiles().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = {
                        when {
                            canReadFiles -> fileDao.getFileUuids().awaitAsList()
                            else -> fileDao.getReadableFileUuidsOfUser(userUuid = account.userUuid).awaitAsList()
                        }
                    },
                    delete = { fileDao.deleteFilesByUuids(fileUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncFile(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.FILE, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<FileMetadata>(
            tag = TAG,
            name = "file",
            job = job,
            database = database,
            url = URL.Files,
            save = { syncFilesInDatabase(files = listOf(it)) }
        )
    }

    override suspend fun executeUpsertFile(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validateAnyPermission(tag = TAG, permissionType = PermissionType.FILE)?.let { return@withContext it.toJobResult() }

        var stored: FileMetadata? = null
        val result = httpClient.postItem<FileMetadata>(
            tag = TAG,
            name = "file",
            job = job,
            database = database,
            url = URL.Files,
            send = ::postFile,
            save = {
                syncFilesInDatabase(files = listOf(it))
                stored = it
            }
        )
        if (result is JobResult.Success) stored?.takeIf { it.size != null }?.let { deleteFile(path = getUploadPath(uuid = it.uuid)) }
        result
    }

    /**
     * Posts a file, with its content when the file is not deleted and this device still holds the copy kept for the upload.
     *
     * @param request The request data.
     * @param file The file.
     * @return The file as stored on the server, or the failure.
     */
    private suspend fun postFile(request: HttpRequest, file: FileMetadata): HttpResult<FileMetadata> {
        val path = getUploadPath(uuid = file.uuid)
        val size = if (file.deletedAt == null) getContentSize(path = path) else null
        return when (size) {
            null -> httpClient.post(request = request, body = file)
            else -> httpClient.postContent(request = request, body = file, size = size, onSend = { channel -> readContent(path = path) { channel.writeFully(value = it) } })
        }
    }

    /**
     * Downloads the content of a file.
     *
     * @param uuid The unique identifier of the file.
     * @param path The path the content is saved to.
     * @return `true` if the whole content was saved, `false` otherwise.
     */
    private suspend fun downloadContent(uuid: Uuid, path: String): Boolean =
        when (val result = httpClient.getContent(request = HttpRequest(url = URL.Files), uuid = uuid) { writeContent(path = path, content = it) }) {
            is HttpResult.Success -> result.data
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to download file $uuid", throwable = result.error)
                false
            }
        }

    /**
     * Gets the path of the copy kept until the content of a file is uploaded.
     *
     * @param uuid The unique identifier of the file.
     * @return The path, in the data directory.
     */
    private fun getUploadPath(uuid: Uuid): String = "$appDataPath/uploads/$uuid"

    /**
     * Checks a size against [ServerConfigs.maxFileSize].
     *
     * @receiver The size in bytes, or `null` when it is unknown.
     * @return `true` if the server refuses a content of this size.
     */
    private fun Long?.isTooLarge(): Boolean = this != null && this > ServerConfigs.value.maxFileSize

    /**
     * Turns the name of a file into one that is safe to save on every platform and stays inside its directory, keeping its extension.
     *
     * @receiver The name of the file.
     * @return The safe name.
     */
    private fun String.toFileName(): String = map { if (it.isISOControl() || it in RESERVED_CHARACTERS) '_' else it }
        .joinToString(separator = "")
        .takeLast(n = MAX_NAME_LENGTH)
        .trim { it == '.' || it.isWhitespace() }
        .ifEmpty { "file" }

    /**
     * Saves the files that have no local row, or that are not older than it.
     *
     * @param files The files to save.
     */
    private suspend fun syncFilesInDatabase(files: List<FileMetadata>) = mergePage(
        items = files,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> fileDao.getFilesByUuids(fileUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertFileInDatabase(file = it) }
    )

    /**
     * Inserts or updates a file in the local database.
     *
     * @param file The [FileMetadata] domain model containing the details to save.
     * @return `true` if the file was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertFileInDatabase(file: FileMetadata): Boolean =
        fileDao.upsertFile(FileMetadata = file.toFileMetadataSchema()) > 0

    companion object {
        private const val TAG = "FileGateway"

        /** The characters some file system does not allow in a name. */
        private const val RESERVED_CHARACTERS = "/\\:*?\"<>|"
        /** The most characters kept of the name of a file. */
        private const val MAX_NAME_LENGTH = 80
    }
}
