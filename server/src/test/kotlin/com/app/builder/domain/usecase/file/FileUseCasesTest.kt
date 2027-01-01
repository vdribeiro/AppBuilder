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
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.file.NoOpFileStorage
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class FileUseCasesTest: TestCase() {

    /** Verifies that a file is saved with its content, which sets its size. */
    @Test
    fun upsertFileWithContent() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val content = "file content".encodeToByteArray()
        val file = FileMetadata(name = "notes.txt", contentType = "text/plain", checksum = hash(content = "file content"), userUuid = FakeData.user.uuid)
        val stored = file.copy(size = content.size.toLong())

        assertEquals(expected = Outcome.Success(data = stored), actual = fileUseCases.upsertFile(file = file.copy(size = 1L), content = ByteReadChannel(content = content)))

        assertEquals(expected = stored, actual = fileUseCases.getFile(uuid = file.uuid).successData().unstamped())
        assertContentEquals(expected = content, actual = fileUseCases.readFile(uuid = file.uuid).successData().toByteArray())
    }

    /** Verifies that a new file is refused when its content is missing, unless the file is deleted, and that the content can then come with a later write. */
    @Test
    fun upsertFileWithoutContent() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val file = FileMetadata(name = "notes.txt", checksum = hash(content = "file content"), userUuid = FakeData.user.uuid)
        val deleted = file.copy(deletedAt = now())

        assertEquals(expected = Outcome.Invalid, actual = fileUseCases.upsertFile(file = file))
        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.getFile(uuid = file.uuid))

        assertEquals(expected = Outcome.Success(data = deleted), actual = fileUseCases.upsertFile(file = deleted))
        assertEquals(expected = Outcome.Success(data = file), actual = fileUseCases.upsertFile(file = file))
        assertEquals(expected = 12L, actual = fileUseCases.upsertFile(file = file, content = ByteReadChannel(text = "file content")).successData().size)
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
        val checksum = hash(content = "content")
        val ownFile = FileMetadata(name = "own.txt", checksum = checksum, size = 7L, userUuid = FakeData.user.uuid)
        val publicFile = FileMetadata(name = "public.txt", checksum = checksum, size = 7L, public = true, userUuid = FakeData.adminUser.uuid)
        val privateFile = FileMetadata(name = "private.txt", checksum = checksum, size = 7L, userUuid = FakeData.adminUser.uuid)
        listOf(ownFile, publicFile, privateFile).forEach { fileUseCases.upsertFile(file = it, content = ByteReadChannel(text = "content")).successData() }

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
        val stored = fileUseCases.upsertFile(file = file, content = ByteReadChannel(text = "file content")).successData()
        val updated = stored.copy(name = "renamed.txt", public = true, modifiedAt = now() + 1.seconds, deletedAt = now())

        fileUseCases.upsertFile(file = updated.copy(createdAt = now() + 1.seconds, size = 1L)).successData()
        assertEquals(expected = updated, actual = fileUseCases.getFile(uuid = stored.uuid).successData().unstamped())
    }

    /** Verifies that content not matching the checksum is refused, and that it changes neither a stored file nor its content. */
    @Test
    fun upsertFileWithAnotherContent() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val file = FileMetadata(name = "notes.txt", checksum = hash(content = "first"), userUuid = FakeData.user.uuid)

        assertEquals(expected = Outcome.Invalid, actual = fileUseCases.upsertFile(file = file, content = ByteReadChannel(text = "f1rst")))
        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.getFile(uuid = file.uuid))
        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.readFile(uuid = file.uuid))

        val stored = fileUseCases.upsertFile(file = file, content = ByteReadChannel(text = "first")).successData()
        val replaced = file.copy(checksum = hash(content = "second"), modifiedAt = now() + 1.seconds)
        assertEquals(expected = Outcome.Invalid, actual = fileUseCases.upsertFile(file = replaced, content = ByteReadChannel(text = "s3cond")))
        assertEquals(expected = Outcome.Invalid, actual = fileUseCases.upsertFile(file = replaced))
        assertEquals(expected = stored, actual = fileUseCases.getFile(uuid = file.uuid).successData().unstamped())
        assertContentEquals(expected = "first".encodeToByteArray(), actual = fileUseCases.readFile(uuid = file.uuid).successData().toByteArray())
    }

    /** Verifies that content sent again with the same checksum is ignored, and that content with another checksum replaces the stored one. */
    @Test
    fun replaceContent() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val file = FileMetadata(name = "notes.txt", checksum = hash(content = "first"), userUuid = FakeData.user.uuid)
        val replaced = file.copy(checksum = hash(content = "second"), modifiedAt = now() + 1.seconds)
        val stored = fileUseCases.upsertFile(file = file, content = ByteReadChannel(text = "first")).successData()

        assertEquals(expected = Outcome.Success(data = stored), actual = fileUseCases.upsertFile(file = file, content = ByteReadChannel(text = "other")))
        assertContentEquals(expected = "first".encodeToByteArray(), actual = fileUseCases.readFile(uuid = file.uuid).successData().toByteArray())

        assertEquals(expected = Outcome.Success(data = replaced.copy(size = 6L)), actual = fileUseCases.upsertFile(file = replaced, content = ByteReadChannel(text = "second")))
        assertEquals(expected = replaced.copy(size = 6L), actual = fileUseCases.getFile(uuid = file.uuid).successData().unstamped())
        assertContentEquals(expected = "second".encodeToByteArray(), actual = fileUseCases.readFile(uuid = file.uuid).successData().toByteArray())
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
            "upsertFile with content" to fileUseCases.upsertFile(file = file, content = ByteReadChannel(text = "content"))
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }

    /** Verifies that a storage that can't store the content fails the write, leaving no new file and a stored file as it was. */
    @Test
    fun storageFailureChangesNothing() = runServerTest {
        val fileUseCases = dependency.get()
            .useCases
            .fileUseCases
        val failingUseCases = FileGateway(database = database.get(), fileStorage = NoOpFileStorage)
        val file = FileMetadata(name = "notes.txt", checksum = hash(content = "first"), userUuid = FakeData.user.uuid)

        assertEquals(expected = Outcome.Error, actual = failingUseCases.upsertFile(file = file, content = ByteReadChannel(text = "first")))
        assertEquals(expected = Outcome.NotFound, actual = fileUseCases.getFile(uuid = file.uuid))

        val stored = fileUseCases.upsertFile(file = file, content = ByteReadChannel(text = "first")).successData()
        assertEquals(expected = Outcome.Error, actual = failingUseCases.upsertFile(file = file.copy(checksum = hash(content = "second")), content = ByteReadChannel(text = "second")))
        assertEquals(expected = stored, actual = fileUseCases.getFile(uuid = file.uuid).successData().unstamped())
    }
}
