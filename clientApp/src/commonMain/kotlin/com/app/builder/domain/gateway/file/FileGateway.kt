package com.app.builder.domain.gateway.file

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.FileMetadataSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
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

        httpClient.postItem<FileMetadata>(
            tag = TAG,
            name = "file",
            job = job,
            database = database,
            url = URL.Files,
            save = { syncFilesInDatabase(files = listOf(it)) }
        )
    }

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
    }
}
