package com.app.builder.domain.gateway.file

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class FileUseCasesTest: TestCase() {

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
}
