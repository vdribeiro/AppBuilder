package com.app.builder.domain.usecase.file

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.toByteArray
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.security.hash
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.domain.file.FakeFileStorage
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.file.FileStorage
import com.app.builder.domain.file.NoOpFileStorage
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class FileUseCasesTest: TestCase() {

    /** Verifies that a new file has no content until it is uploaded, which stores it and sets the size of the file. */
    @Test
    fun uploadContent() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val content = "file content".encodeToByteArray()
        val file = FileMetadata(name = "notes.txt", contentType = "text/plain", checksum = hash(content = "file content"), userUuid = FakeData.user.uuid)

        assertEquals(expected = Outcome.Success(data = Unit), actual = fileUseCases.upsertFile(file = file.copy(size = 1L)))
        assertEquals(expected = file, actual = fileUseCases.getFile(uuid = file.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.readFile(uuid = file.uuid))

        val stored = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(content = content)).successData()

        assertEquals(expected = file.copy(size = content.size.toLong()), actual = stored.unstamped())
        assertEquals(expected = Outcome.Success(data = stored), actual = fileUseCases.getFile(uuid = file.uuid))
        assertContentEquals(expected = content, actual = fileUseCases.readFile(uuid = file.uuid).successData().toByteArray())
    }

    /** Verifies that a file that was never uploaded is not found, neither its metadata nor its content. */
    @Test
    fun unknownFile() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val uuid = uuid()

        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.getFile(uuid = uuid))
        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.readFile(uuid = uuid))
    }

    /** Verifies that fetching the files of a user returns its own and the public ones, and that fetching without a user returns every file. */
    @Test
    fun getFilesOfUser() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val ownFile = FileMetadata(name = "own.txt", userUuid = FakeData.user.uuid)
        val publicFile = FileMetadata(name = "public.txt", public = true, userUuid = FakeData.adminUser.uuid)
        val privateFile = FileMetadata(name = "private.txt", userUuid = FakeData.adminUser.uuid)
        listOf(ownFile, publicFile, privateFile).forEach { fileUseCases.upsertFile(file = it).successData() }

        suspend fun files(userUuid: Uuid?) = fileUseCases
            .getFiles(userUuid = userUuid, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize)
            .successData()
            .unstamped()
            .toSet()

        assertEquals(expected = setOf(ownFile, publicFile), actual = files(userUuid = FakeData.user.uuid))
        assertEquals(expected = setOf(ownFile, publicFile, privateFile), actual = files(userUuid = null))
    }

    /** Verifies that updating a file changes its metadata but keeps its creation time and size. */
    @Test
    fun updateFile() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val file = FileMetadata(name = "notes.txt", contentType = "text/plain", checksum = hash(content = "file content"), userUuid = FakeData.user.uuid)
        fileUseCases.upsertFile(file = file).successData()
        val stored = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "file content")).successData().unstamped()
        val updated = stored.copy(name = "renamed.txt", public = true, modifiedAt = now() + 1.seconds, deletedAt = now())

        assertEquals(expected = Outcome.Success(data = Unit), actual = fileUseCases.upsertFile(file = updated.copy(createdAt = now() + 1.seconds, size = 1L)))
        assertEquals(expected = updated, actual = fileUseCases.getFile(uuid = stored.uuid).successData().unstamped())
    }

    /** Verifies that content not matching the checksum is refused and deleted, and that the matching content can still be uploaded. */
    @Test
    fun uploadContentWithAnotherChecksum() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val file = FileMetadata(name = "notes.txt", checksum = hash(content = "file content"), userUuid = FakeData.user.uuid)
        fileUseCases.upsertFile(file = file).successData()

        assertEquals(expected = Outcome.Invalid, actual = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "file c0ntent")))
        assertEquals(expected = file, actual = fileUseCases.getFile(uuid = file.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.readFile(uuid = file.uuid))

        assertEquals(expected = 12L, actual = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "file content")).successData().size)
    }

    /** Verifies that stored content is kept when content is uploaded again, and is replaced only after the checksum changes, which removes the size until the new content arrives. */
    @Test
    fun replaceContent() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val file = FileMetadata(name = "notes.txt", checksum = hash(content = "first"), userUuid = FakeData.user.uuid)
        val replaced = file.copy(checksum = hash(content = "second"), modifiedAt = now() + 1.seconds)
        fileUseCases.upsertFile(file = file).successData()
        val stored = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "first")).successData()

        assertEquals(expected = Outcome.Success(data = stored), actual = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "second")))
        assertContentEquals(expected = "first".encodeToByteArray(), actual = fileUseCases.readFile(uuid = file.uuid).successData().toByteArray())

        fileUseCases.upsertFile(file = replaced).successData()
        assertEquals(expected = replaced, actual = fileUseCases.getFile(uuid = file.uuid).successData().unstamped())
        assertEquals(expected = replaced.copy(size = 6L), actual = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "second")).successData().unstamped())
        assertContentEquals(expected = "second".encodeToByteArray(), actual = fileUseCases.readFile(uuid = file.uuid).successData().toByteArray())
    }

    /** Verifies that content whose checksum is replaced while it is being stored is a conflict, and is deleted. */
    @Test
    fun checksumChangesDuringTheUpload() = runServerTest {
        val file = FileMetadata(name = "notes.txt", checksum = hash(content = "first"), userUuid = FakeData.user.uuid)
        val replaced = file.copy(checksum = hash(content = "second"))
        val storage = FakeFileStorage()
        val changingStorage = object: FileStorage by storage {
            override suspend fun write(uuid: Uuid, content: ByteReadChannel): Long? {
                dependency.get().useCases.fileUseCases.upsertFile(file = replaced).successData()
                return storage.write(uuid = uuid, content = content)
            }
        }
        val fileUseCases = FileGateway(database = database.get(), fileStorage = changingStorage)
        fileUseCases.upsertFile(file = file).successData()

        assertEquals(expected = Outcome.Conflict, actual = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "first")))
        assertEquals(expected = replaced, actual = fileUseCases.getFile(uuid = file.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.readFile(uuid = file.uuid))
    }

    /** Verifies that when the database fails, its reads and writes report [Outcome.Error] rather than an empty list or a missing file. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val file = FileMetadata(name = "notes.txt", userUuid = FakeData.user.uuid)
        database.get().reset()

        listOf(
            "getFiles" to fileUseCases.getFiles(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize),
            "getFile" to fileUseCases.getFile(uuid = file.uuid),
            "upsertFile" to fileUseCases.upsertFile(file = file),
            "uploadContent" to fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "content"))
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }

    /** Verifies that uploading the content of an unknown file is not found, and that a storage that can't store the content fails the upload and leaves the file without a size. */
    @Test
    fun uploadContentFails() = runServerTest {
        val fileUseCases = FileGateway(database = database.get(), fileStorage = NoOpFileStorage)
        val file = FileMetadata(name = "notes.txt", contentType = "text/plain", checksum = hash(content = "file content"), userUuid = FakeData.user.uuid)
        fileUseCases.upsertFile(file = file).successData()

        assertEquals(expected = Outcome.Error, actual = fileUseCases.uploadContent(uuid = file.uuid, content = ByteReadChannel(text = "file content")))
        assertEquals(expected = file, actual = fileUseCases.getFile(uuid = file.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = dependency.get().useCases.fileUseCases.uploadContent(uuid = uuid(), content = ByteReadChannel(text = "file content")))
    }
}
