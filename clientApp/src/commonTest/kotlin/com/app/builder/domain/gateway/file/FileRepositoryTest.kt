package com.app.builder.domain.gateway.file

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.platform.appDataPath
import com.app.builder.core.security.uuid
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.FakePickedFile
import com.app.builder.data.storage.deleteFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.data.storage.listFiles
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.toJobSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class FileRepositoryTest: TestCase() {

    /** The content of [FakePickedFile], which [FakeData.file] has the checksum of. */
    private val content = "abc".encodeToByteArray()

    override suspend fun beforeTest() {
        super.beforeTest()
        deleteUploads()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.files = listOf(FakeData.file)
    }

    override suspend fun afterTest() {
        deleteUploads()
        super.afterTest()
    }

    /** Verifies that executing a files sync job succeeds, records the last sync timestamp, and populates the file list. */
    @Test
    fun executeSyncFiles() = runUnitTest {
        val fileUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .fileUseCases
        val fileRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .fileRepository
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.FILES_LAST_SYNC_UTC))
        assertTrue(actual = fileUseCases.observeFiles().firstOrNull().orEmpty().isEmpty())

        val jobResult = fileRepository.executeSyncFiles(job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.FILES_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = FakeData.file), actual = fileUseCases.observeFiles().firstOrNull().orEmpty())
    }

    /** Verifies that a files sync saves the latest server receipt time less the sync overlap as its watermark, and that the next files sync sends that watermark. */
    @Test
    fun executeSyncFilesSendsTheSavedWatermark() = runUnitTest {
        val fileRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .fileRepository
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.GET)
        val receivedAt = now()

        assertTrue(actual = fileRepository.executeSyncFiles(job = job) is JobResult.Success)
        val watermark = (receivedAt - ClientConfigs.value.syncOverlapMillis.milliseconds).toString()
        assertEquals(expected = watermark, actual = AppFile.sync.watermark(key = SyncFile.Key.FILES_LAST_SYNC_UTC))

        it.scheduler.advanceTimeBy(delayTime = 10.minutes)
        assertTrue(actual = fileRepository.executeSyncFiles(job = job) is JobResult.Success)
        val fileRequests = httpClientEngine.requestHistory.filter { request -> request.url.encodedPath == URL.Files.path }
        assertEquals(expected = listOf(null, watermark), actual = fileRequests.map { request -> request.url.parameters[Query.LastSyncUtc.parameter] })
    }

    /** Verifies that a files sync whose watermark is older than the tombstone retention runs a full sync, and deletes the local files it didn't receive unless they have a pending or running job. */
    @Test
    fun executeSyncFilesWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val fileUseCases = userDependency.useCases.fileUseCases
        val fileRepository = userDependency.repositories.fileRepository
        val database = dependency.get().database
        val removed = FakeData.file.copy(uuid = uuid(), name = "Removed")
        val queued = FakeData.file.copy(uuid = uuid(), name = "Queued")
        database.fileMetadataQueries.upsertFile(FileMetadata = removed.toFileMetadataSchema())
        database.fileMetadataQueries.upsertFile(FileMetadata = queued.toFileMetadataSchema())
        database.jobQueries.upsertJob(Job = Job(userUuid = FakeData.adminAccount.userUuid, entityUuid = queued.uuid, entityType = EntityType.FILE, type = Job.Type.POST).toJobSchema())
        AppFile.sync.saveWatermark(key = SyncFile.Key.FILES_LAST_SYNC_UTC, latestReceivedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes)
        val expired = AppFile.sync.watermark(key = SyncFile.Key.FILES_LAST_SYNC_UTC)

        assertTrue(actual = fileRepository.executeSyncFiles(job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.GET)) is JobResult.Success)

        val fileRequests = httpClientEngine.requestHistory.filter { request -> request.url.encodedPath == URL.Files.path }
        assertEquals(expected = listOf(expired, null), actual = fileRequests.map { request -> request.url.parameters[Query.LastSyncUtc.parameter] })
        assertNull(actual = fileUseCases.observeFile(uuid = removed.uuid).firstOrNull())
        assertEquals(expected = queued, actual = fileUseCases.observeFile(uuid = queued.uuid).firstOrNull())
        assertEquals(expected = FakeData.file, actual = fileUseCases.observeFile(uuid = FakeData.file.uuid).firstOrNull())
        assertTrue(actual = AppFile.sync.watermark(key = SyncFile.Key.FILES_LAST_SYNC_UTC) != expired)
    }

    /** Verifies that a files sync deletes the local files deleted longer than the tombstone retention ago, unless they have a pending or running job, and keeps the recently deleted ones. */
    @Test
    fun executeSyncFilesPurgesOldDeletedFiles() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val fileUseCases = userDependency.useCases.fileUseCases
        val fileRepository = userDependency.repositories.fileRepository
        val database = dependency.get().database
        val expiredDeletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days
        val old = FakeData.file.copy(uuid = uuid(), deletedAt = expiredDeletedAt)
        val oldQueued = FakeData.file.copy(uuid = uuid(), deletedAt = expiredDeletedAt)
        val oldCompleted = FakeData.file.copy(uuid = uuid(), deletedAt = expiredDeletedAt)
        val recent = FakeData.file.copy(uuid = uuid(), deletedAt = now() - 1.days)
        listOf(old, oldQueued, oldCompleted, recent).forEach { database.fileMetadataQueries.upsertFile(FileMetadata = it.toFileMetadataSchema()) }
        database.jobQueries.upsertJob(Job = Job(userUuid = FakeData.adminAccount.userUuid, entityUuid = oldQueued.uuid, entityType = EntityType.FILE, type = Job.Type.POST).toJobSchema())
        database.jobQueries.upsertJob(Job = Job(userUuid = FakeData.adminAccount.userUuid, entityUuid = oldCompleted.uuid, entityType = EntityType.FILE, type = Job.Type.POST, state = Job.State.COMPLETE).toJobSchema())

        assertTrue(actual = fileRepository.executeSyncFiles(job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.GET)) is JobResult.Success)

        assertNull(actual = fileUseCases.observeFile(uuid = old.uuid).firstOrNull())
        assertNull(actual = fileUseCases.observeFile(uuid = oldCompleted.uuid).firstOrNull())
        assertEquals(expected = oldQueued, actual = fileUseCases.observeFile(uuid = oldQueued.uuid).firstOrNull())
        assertEquals(expected = recent, actual = fileUseCases.observeFile(uuid = recent.uuid).firstOrNull())
    }

    /** Verifies that executing a files sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncFilesOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val fileRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .fileRepository

        val jobResult = fileRepository.executeSyncFiles(job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that executing an upsert file job fails without a payload and succeeds once the file is encoded into it. */
    @Test
    fun executeUpsertFile() = runUnitTest {
        val fileUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .fileUseCases
        val fileRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .fileRepository

        assertNull(actual = fileUseCases.observeFile(uuid = FakeData.file.uuid).firstOrNull())

        val file = FakeData.file.copy(name = "Posted Name")
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.POST)
        assertTrue(actual = fileRepository.executeUpsertFile(job = job) is JobResult.Error)

        val jobResult = fileRepository.executeUpsertFile(job = job.copy(payload = encode(value = file)))
        assertTrue(actual = jobResult is JobResult.Success)

        assertEquals(expected = file, actual = fileUseCases.observeFile(uuid = FakeData.file.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert file job fails when the http client flag is disabled. */
    @Test
    fun executeUpsertFileOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val fileRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .fileRepository

        val job = Job(
            userUuid = Uuid.NIL,
            entityType = EntityType.FILE,
            type = Job.Type.POST,
            payload = encode(value = FakeData.file)
        )
        val jobResult = fileRepository.executeUpsertFile(job = job)
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Deletes the contents waiting for their upload. */
    private suspend fun deleteUploads() = uploads().forEach { deleteFile(path = it) }

    /**
     * Lists the contents waiting for their upload.
     *
     * @return The path of each content.
     */
    private suspend fun uploads(): List<String> = listFiles(path = "$appDataPath/uploads").map { it.path }

    /**
     * Adds a [FakePickedFile] and gets its metadata.
     *
     * @param fileUseCases The use cases adding it.
     * @return The added file.
     */
    private suspend fun addedFile(fileUseCases: FileUseCases): FileMetadata {
        val result = assertIs<AddFileResult.Added>(value = fileUseCases.addFile(file = FakePickedFile()))
        return assertNotNull(actual = fileUseCases.observeFile(uuid = result.uuid).first())
    }

    /**
     * Builds the job that posts [file].
     *
     * @param file The file.
     * @return The job.
     */
    private fun job(file: FileMetadata): Job =
        Job(userUuid = FakeData.adminUser.uuid, entityUuid = file.uuid, entityType = EntityType.FILE, type = Job.Type.POST, payload = encode(value = file))

    /** Verifies that posting a file sends its content along, saves the size and deletes the copy kept for it, and that a later change sends only the metadata. */
    @Test
    fun contentGoesAlongWithTheFile() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val fileUseCases = userDependency.useCases.fileUseCases
        val fileRepository = userDependency.repositories.fileRepository
        val file = addedFile(fileUseCases = fileUseCases)

        assertEquals(expected = JobResult.Success, actual = fileRepository.executeUpsertFile(job = job(file = file)))

        assertContentEquals(expected = content, actual = mockServer.fileContents[file.uuid])
        val stored = assertNotNull(actual = fileUseCases.observeFile(uuid = file.uuid).first())
        assertEquals(expected = 3L, actual = stored.size)
        assertTrue(actual = uploads().isEmpty())

        mockServer.fileContents = emptyMap()
        assertEquals(expected = JobResult.Success, actual = fileRepository.executeUpsertFile(job = job(file = stored.copy(name = "Renamed.pdf", modifiedAt = now()))))
        assertTrue(actual = mockServer.fileContents.isEmpty())
    }

    /** Verifies that a failed request keeps the content, and that a deleted file is posted without its content but keeps it for a restore. */
    @Test
    fun contentIsKeptUntilUploaded() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val fileUseCases = userDependency.useCases.fileUseCases
        val fileRepository = userDependency.repositories.fileRepository
        val file = addedFile(fileUseCases = fileUseCases)

        ClientFlags.set { it.copy(http = false) }
        assertIs<JobResult.Error>(value = fileRepository.executeUpsertFile(job = job(file = file)))
        assertEquals(expected = 1, actual = uploads().size)

        ClientFlags.set { it.copy(http = true) }
        assertEquals(expected = JobResult.Success, actual = fileRepository.executeUpsertFile(job = job(file = file.copy(modifiedAt = now(), deletedAt = now()))))
        assertTrue(actual = mockServer.fileContents.isEmpty())
        assertEquals(expected = 1, actual = uploads().size)
    }

    /** An account without any permission, so every file operation is refused. */
    private val unauthorizedAccount: Account = FakeData.account.copy(permissions = emptyMap())

    /** An account that creates, edits and deletes only the files its user owns, and reads them and the public ones. */
    private val ownAccount: Account = FakeData.account.copy(permissions = mapOf(PermissionType.FILE to PermissionType.FILE.full.mapValues { PermissionScope.MINE }))

    /** A file owned by the user of [ownAccount]. */
    private val ownFile = FakeData.file.copy(uuid = uuid(), name = "Own", userUuid = ownAccount.userUuid)

    /** A file owned by a user that is neither the admin nor the user of [ownAccount]. */
    private val strangerFile = FakeData.file.copy(uuid = uuid(), name = "Stranger", userUuid = uuid())

    /** A public file owned by a user that is neither the admin nor the user of [ownAccount]. */
    private val publicFile = FakeData.file.copy(uuid = uuid(), name = "Public", public = true, userUuid = uuid())

    /** A file owned by the admin user. */
    private val adminFile = FakeData.file.copy(uuid = uuid(), name = "Admin", userUuid = FakeData.adminUser.uuid)

    /**
     * Lists the jobs queued in the scheduler, in every state.
     *
     * @return The queued jobs, oldest first.
     */
    private suspend fun queuedJobs(): List<database.Job> = dependency.get()
        .database
        .jobQueries
        .getJobsByState(states = Job.State.entries)
        .awaitAsList()

    /** Verifies that requesting a file list sync and a single file sync queues a get job for each. */
    @Test
    fun syncFilesQueuesGetJobs() = runUnitTest {
        val fileRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .fileRepository

        fileRepository.syncFiles()
        fileRepository.syncFile(uuid = FakeData.file.uuid)

        val jobs = queuedJobs().filter { it.entityType == EntityType.FILE && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.file.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that a user without read permission observes no files, queues no sync and fails every sync job. */
    @Test
    fun withoutReadPermission() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = unauthorizedAccount)
        val fileUseCases = userDependency.useCases.fileUseCases
        val fileRepository = userDependency.repositories.fileRepository

        assertEquals(expected = emptyList(), actual = fileUseCases.observeFiles().firstOrNull())
        assertNull(actual = fileUseCases.observeFile(uuid = FakeData.file.uuid).firstOrNull())

        fileRepository.syncFiles()
        fileRepository.syncFile(uuid = FakeData.file.uuid)
        assertTrue(actual = queuedJobs().isEmpty())

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.file.uuid, entityType = EntityType.FILE, type = Job.Type.GET)
        assertTrue(actual = fileRepository.executeSyncFiles(job = job) is JobResult.Error)
        assertTrue(actual = fileRepository.executeSyncFile(job = job) is JobResult.Error)
    }

    /** Verifies that a user that reads only its own files syncs with its own watermark and observes only the files it owns and the public ones. */
    @Test
    fun ownScopeReadsOwnAndPublicFiles() = runUnitTest {
        mockServer.files = listOf(strangerFile, ownFile, publicFile, adminFile)
        val userDependency = dependency.get().getUserDependency(account = ownAccount)
        val fileUseCases = userDependency.useCases.fileUseCases
        val fileRepository = userDependency.repositories.fileRepository

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.GET)
        assertTrue(actual = fileRepository.executeSyncFiles(job = job) is JobResult.Success)
        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.OWN_FILES_LAST_SYNC_UTC, userUuid = ownAccount.userUuid))
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.FILES_LAST_SYNC_UTC))

        assertEquals(expected = setOf(ownFile, publicFile), actual = fileUseCases.observeFiles().firstOrNull().orEmpty().toSet())
        assertEquals(expected = publicFile, actual = fileUseCases.observeFile(uuid = publicFile.uuid).firstOrNull())
        assertEquals(expected = ownFile, actual = fileUseCases.observeFile(uuid = ownFile.uuid).firstOrNull())
        assertNull(actual = fileUseCases.observeFile(uuid = adminFile.uuid).firstOrNull())
        assertNull(actual = fileUseCases.observeFile(uuid = strangerFile.uuid).firstOrNull())
    }

    /** Verifies that a user that reads only its own files queues a get job for the file list and for a single file. */
    @Test
    fun ownScopeQueuesGetJobs() = runUnitTest {
        val fileRepository = dependency.get()
            .getUserDependency(account = ownAccount)
            .repositories
            .fileRepository

        fileRepository.syncFiles()
        fileRepository.syncFile(uuid = ownFile.uuid)

        val jobs = queuedJobs().filter { it.entityType == EntityType.FILE && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, ownFile.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that a full sync of the own files, run after an expired watermark, deletes the own and the public files it didn't receive and keeps the other files of other users. */
    @Test
    fun executeSyncOwnFilesWithExpiredWatermarkKeepsOtherUsers() = runUnitTest {
        mockServer.files = listOf(ownFile)
        val fileRepository = dependency.get()
            .getUserDependency(account = ownAccount)
            .repositories
            .fileRepository
        val fileDao = dependency.get().database.fileMetadataQueries
        val ownRemoved = ownFile.copy(uuid = uuid())
        listOf(ownRemoved, publicFile, adminFile, strangerFile).forEach { fileDao.upsertFile(FileMetadata = it.toFileMetadataSchema()) }
        AppFile.sync.saveWatermark(key = SyncFile.Key.OWN_FILES_LAST_SYNC_UTC, userUuid = ownAccount.userUuid, latestReceivedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes)

        assertTrue(actual = fileRepository.executeSyncFiles(job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.GET)) is JobResult.Success)

        assertNull(actual = fileDao.getFile(fileUuid = ownRemoved.uuid).awaitAsOneOrNull())
        assertNull(actual = fileDao.getFile(fileUuid = publicFile.uuid).awaitAsOneOrNull())
        assertNotNull(actual = fileDao.getFile(fileUuid = ownFile.uuid).awaitAsOneOrNull())
        assertNotNull(actual = fileDao.getFile(fileUuid = adminFile.uuid).awaitAsOneOrNull())
        assertNotNull(actual = fileDao.getFile(fileUuid = strangerFile.uuid).awaitAsOneOrNull())
    }

    /** Verifies that a files sync keeps a local file that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncFilesResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val fileUseCases = userDependency.useCases.fileUseCases
        val fileRepository = userDependency.repositories.fileRepository
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.GET)

        val newer = FakeData.file.copy(modifiedAt = FakeData.file.modifiedAt + 1.hours, name = "Local")
        fileUseCases.upsertFile(file = newer)
        assertTrue(actual = fileRepository.executeSyncFiles(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = fileUseCases.observeFile(uuid = FakeData.file.uuid).firstOrNull())

        val older = FakeData.file.copy(modifiedAt = FakeData.file.modifiedAt - 1.hours, name = "Local")
        fileUseCases.upsertFile(file = older)
        assertTrue(actual = fileRepository.executeSyncFiles(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.file, actual = fileUseCases.observeFile(uuid = FakeData.file.uuid).firstOrNull())
    }

    /** Verifies that a single file sync keeps a local file that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncFileResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val fileUseCases = userDependency.useCases.fileUseCases
        val fileRepository = userDependency.repositories.fileRepository
        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.file.uuid, entityType = EntityType.FILE, type = Job.Type.GET)

        val newer = FakeData.file.copy(modifiedAt = FakeData.file.modifiedAt + 1.hours, name = "Local")
        fileUseCases.upsertFile(file = newer)
        assertTrue(actual = fileRepository.executeSyncFile(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = fileUseCases.observeFile(uuid = FakeData.file.uuid).firstOrNull())

        val older = FakeData.file.copy(modifiedAt = FakeData.file.modifiedAt - 1.hours, name = "Local")
        fileUseCases.upsertFile(file = older)
        assertTrue(actual = fileRepository.executeSyncFile(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.file, actual = fileUseCases.observeFile(uuid = FakeData.file.uuid).firstOrNull())
    }

    /** Verifies that a single file sync job without an entity UUID fails. */
    @Test
    fun executeSyncFileWithoutEntityUuid() = runUnitTest {
        val fileRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .fileRepository

        val jobResult = fileRepository.executeSyncFile(job = Job(userUuid = Uuid.NIL, entityType = EntityType.FILE, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }
}
