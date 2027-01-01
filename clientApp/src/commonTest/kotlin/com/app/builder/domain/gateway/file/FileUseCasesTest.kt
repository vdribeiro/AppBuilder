package com.app.builder.domain.gateway.file

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.platform.appCachePath
import com.app.builder.core.platform.appDataPath
import com.app.builder.core.security.uuid
import com.app.builder.data.http.URL
import com.app.builder.data.storage.FakePickedFile
import com.app.builder.data.storage.deleteFile
import com.app.builder.data.storage.listFiles
import com.app.builder.domain.EntityType
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class FileUseCasesTest: TestCase() {

    /** The content of [FakePickedFile], which [FakeData.file] has the checksum of. */
    private val content = "abc".encodeToByteArray()

    override suspend fun beforeTest() {
        super.beforeTest()
        deleteUploads()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    override suspend fun afterTest() {
        deleteUploads()
        super.afterTest()
    }

    /** Verifies that upserting a file makes it observable both individually and in the file list. */
    @Test
    fun crudFile() = runUnitTest {
        val fileUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .fileUseCases

        assertTrue(actual = fileUseCases.observeFiles().firstOrNull().orEmpty().isEmpty())
        fileUseCases.upsertFile(file = FakeData.file)
        assertEquals(expected = listOf(element = FakeData.file), actual = fileUseCases.observeFiles().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.file, actual = fileUseCases.observeFile(uuid = FakeData.file.uuid).firstOrNull())
    }

    /** Verifies that the file list includes the deleted files. */
    @Test
    fun filterFiles() = runUnitTest {
        val fileUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .fileUseCases
        val deletedFile = FakeData.file.copy(uuid = uuid(), deletedAt = now())

        fileUseCases.upsertFile(file = FakeData.file)
        fileUseCases.upsertFile(file = deletedFile)

        assertEquals(expected = setOf(FakeData.file, deletedFile), actual = fileUseCases.observeFiles().firstOrNull().orEmpty().toSet())
    }

    /** The permissions of an account that creates and edits only the files its user owns, reads them and the public ones, and deletes none. */
    private val ownFilePermissions = mapOf(PermissionType.FILE to (PermissionType.FILE.full - PermissionAction.DELETE).mapValues { PermissionScope.MINE })

    /** Verifies that a user that creates and edits only its own files creates and edits a file it owns, but can't delete it, give it to another user or create a file owned by another user. */
    @Test
    fun ownScopeWritesOnlyOwnFiles() = runUnitTest {
        val account = FakeData.account.copy(permissions = ownFilePermissions)
        val fileUseCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
            .fileUseCases
        val ownFile = FakeData.file.copy(userUuid = account.userUuid)
        val editedFile = ownFile.copy(name = "Edited", public = true)

        fileUseCases.upsertFile(file = ownFile)
        fileUseCases.upsertFile(file = editedFile)
        fileUseCases.upsertFile(file = editedFile.copy(deletedAt = now()))
        fileUseCases.upsertFile(file = editedFile.copy(userUuid = FakeData.adminUser.uuid))
        fileUseCases.upsertFile(file = FakeData.file.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid))

        assertEquals(expected = listOf(element = editedFile), actual = fileUseCases.observeFiles().firstOrNull().orEmpty())
    }

    /** Verifies that a user that writes only its own files can't take a file owned by another user, even a public one, while a user that reads every file observes them all. */
    @Test
    fun ownScopeTakesNoFile() = runUnitTest {
        val adminUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.fileUseCases
        val adminFile = FakeData.file.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)
        val otherFile = FakeData.file.copy(userUuid = uuid(), public = true)
        adminUseCases.upsertFile(file = otherFile)
        adminUseCases.upsertFile(file = adminFile)

        val account = FakeData.account.copy(permissions = ownFilePermissions)
        val fileUseCases = dependency.get().getUserDependency(account = account).useCases.fileUseCases
        fileUseCases.upsertFile(file = otherFile.copy(userUuid = account.userUuid))
        fileUseCases.upsertFile(file = adminFile.copy(userUuid = account.userUuid))

        assertEquals(expected = listOf(element = otherFile), actual = fileUseCases.observeFiles().firstOrNull().orEmpty())
        assertEquals(expected = setOf(otherFile, adminFile), actual = adminUseCases.observeFiles().firstOrNull().orEmpty().toSet())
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
     * Lists the types of the file jobs in the queue.
     *
     * @return The types, oldest job first.
     */
    private suspend fun queuedTypes(): List<Job.Type> = dependency.get()
        .database
        .jobQueries
        .getJobsByState(states = Job.State.entries)
        .awaitAsList()
        .filter { it.entityType == EntityType.FILE && it.type != Job.Type.GET }
        .map { it.type }

    /** Verifies that an added file is a private one of the current user with the checksum of its content, and that one job is queued for it. */
    @Test
    fun addFile() = runUnitTest {
        val fileUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.fileUseCases

        val file = addedFile(fileUseCases = fileUseCases)

        assertEquals(
            expected = FileMetadata(uuid = file.uuid, modifiedAt = file.modifiedAt, name = "Plan.pdf", contentType = "application/pdf", checksum = FakeData.file.checksum, userUuid = FakeData.adminUser.uuid),
            actual = file
        )
        assertTrue(actual = fileUseCases.hasContent(file = file))
        assertEquals(expected = listOf(element = Job.Type.POST), actual = queuedTypes())
    }

    /** Verifies that a file over the size limit is refused, also when its size is only known once copied, and that a file that cannot be copied and an account that cannot create files fail, none leaving a content behind. */
    @Test
    fun addFileRefused() = runUnitTest {
        val fileUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.fileUseCases
        val unauthorizedUseCases = dependency.get().getUserDependency(account = FakeData.account.copy(permissions = emptyMap())).useCases.fileUseCases

        assertEquals(expected = AddFileResult.Failed, actual = fileUseCases.addFile(file = FakePickedFile(content = null)))
        assertEquals(expected = AddFileResult.Failed, actual = unauthorizedUseCases.addFile(file = FakePickedFile()))
        ServerConfigs.set { it.copy(maxFileSize = 2) }
        assertEquals(expected = AddFileResult.TooLarge, actual = fileUseCases.addFile(file = FakePickedFile()))
        assertEquals(expected = AddFileResult.TooLarge, actual = fileUseCases.addFile(file = FakePickedFile(size = null)))

        assertTrue(actual = uploads().isEmpty())
        assertTrue(actual = queuedTypes().isEmpty())
    }

    /** Verifies that a content is downloaded once, then read from the cache, under a name that stays in its own directory. */
    @Test
    fun getContentDownloadsOnce() = runUnitTest {
        val fileUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.fileUseCases
        val file = FakeData.file.copy(name = "../../Plan: 1.pdf", size = 3)
        mockServer.fileContents = mapOf(file.uuid to content)

        val path = assertNotNull(actual = fileUseCases.getContent(file = file))
        assertEquals(expected = path, actual = fileUseCases.getContent(file = file))

        assertEquals(expected = "$appCachePath/files/${file.uuid}/_.._Plan_ 1.pdf", actual = path)
        assertEquals(expected = 1, actual = httpClientEngine.requestHistory.count { it.url.encodedPath == "${URL.Files.path}/${file.uuid}/content" })
    }

    /** Verifies that the device that added a file gets its content before the upload, without a request. */
    @Test
    fun getContentBeforeTheUpload() = runUnitTest {
        val fileUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.fileUseCases
        val file = addedFile(fileUseCases = fileUseCases)

        assertNotNull(actual = fileUseCases.getContent(file = file))

        assertTrue(actual = httpClientEngine.requestHistory.none { it.url.encodedPath.endsWith(suffix = "/content") })
    }

    /** Verifies that a content that is missing or does not match the checksum of the file is refused and not kept. */
    @Test
    fun getContentRefusesAnotherContent() = runUnitTest {
        val fileUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.fileUseCases
        val file = FakeData.file.copy(size = 3)

        assertNull(actual = fileUseCases.getContent(file = file))
        mockServer.fileContents = mapOf(file.uuid to "xyz".encodeToByteArray())
        assertNull(actual = fileUseCases.getContent(file = file))

        assertTrue(actual = listFiles(path = "$appCachePath/files").isEmpty())
    }

    /** Verifies that only an uploaded file, or one whose content this device holds, has a content, and a deleted one never does. */
    @Test
    fun hasContent() = runUnitTest {
        val fileUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.fileUseCases

        assertFalse(actual = fileUseCases.hasContent(file = FakeData.file))
        assertTrue(actual = fileUseCases.hasContent(file = FakeData.file.copy(size = 3)))
        assertFalse(actual = fileUseCases.hasContent(file = FakeData.file.copy(size = 3, deletedAt = now())))
    }
}
