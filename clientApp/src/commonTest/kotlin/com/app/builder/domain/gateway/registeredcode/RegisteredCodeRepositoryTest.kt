package com.app.builder.domain.gateway.registeredcode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RegisteredCodeRepositoryTest: TestCase() {

    /** The registered code the mock server holds. */
    private val registeredCode = FakeData.registeredCode

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.registeredCodes = listOf(registeredCode)
    }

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

    /** Verifies that executing a registered codes sync job succeeds, records the last sync timestamp, and makes the registered code observable by its identifier. */
    @Test
    fun executeSyncRegisteredCodes() = runUnitTest {
        val dependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val useCases = dependency.useCases.registeredCodeUseCases
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.REGISTERED_CODES_LAST_SYNC_UTC))
        assertNull(actual = useCases.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = registeredCode.identifier).first())

        val jobResult = dependency.repositories.registeredCodeRepository.executeSyncRegisteredCodes(job = Job(userUuid = Uuid.NIL, entityType = EntityType.REGISTERED_CODE, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.REGISTERED_CODES_LAST_SYNC_UTC))
        assertEquals(expected = registeredCode, actual = useCases.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = registeredCode.identifier).first())
        assertNull(actual = useCases.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = "another_identifier").first())
    }

    /** Verifies that executing a registered code sync job and an upsert job each save the registered code, and that an upsert job without a payload fails. */
    @Test
    fun executeSyncAndUpsertRegisteredCode() = runUnitTest {
        val dependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val useCases = dependency.useCases.registeredCodeUseCases
        val repository = dependency.repositories.registeredCodeRepository

        val get = Job(userUuid = Uuid.NIL, entityUuid = registeredCode.uuid, entityType = EntityType.REGISTERED_CODE, type = Job.Type.GET)
        assertTrue(actual = repository.executeSyncRegisteredCode(job = get) is JobResult.Success)
        assertEquals(expected = registeredCode, actual = useCases.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = registeredCode.identifier).first())

        val post = Job(userUuid = Uuid.NIL, entityType = EntityType.REGISTERED_CODE, type = Job.Type.POST)
        assertTrue(actual = repository.executeUpsertRegisteredCode(job = post) is JobResult.Error)
        val other = registeredCode.copy(uuid = uuid(), identifier = "04FFEEDDCCBBAA")
        assertTrue(actual = repository.executeUpsertRegisteredCode(job = post.copy(entityUuid = other.uuid, payload = encode(value = other))) is JobResult.Success)
        assertEquals(expected = other, actual = useCases.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = other.identifier).first())
    }

    /** Verifies that registering a code queues its delivery and replaces the earlier registration of the same code, that an invalid one is not registered, and that unregistering a code removes its registration and queues the removal. */
    @Test
    fun registerAndUnregisterCode() = runUnitTest {
        val useCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.registeredCodeUseCases
        val observed = { useCases.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = registeredCode.identifier) }

        useCases.registerCode(registeredCode = registeredCode.copy(identifier = " "))
        useCases.registerCode(registeredCode = registeredCode)
        assertEquals(expected = registeredCode, actual = observed().first())

        val replacement = registeredCode.copy(uuid = uuid(), instruction = RegisteredCode.Instruction.CREATE, entityType = EntityType.TIME_PUNCH, entityUuid = null)
        useCases.registerCode(registeredCode = replacement)
        assertEquals(expected = replacement, actual = observed().first())

        useCases.unregisterCode(type = RegisteredCode.Type.NFC, identifier = registeredCode.identifier)
        assertNull(actual = observed().first())

        val posts = queuedJobs().filter { it.entityType == EntityType.REGISTERED_CODE && it.type == Job.Type.POST }
        assertEquals(expected = setOf(registeredCode.uuid, replacement.uuid), actual = posts.mapNotNull { it.entityUuid }.toSet())
    }

    /** Verifies that an account without the NFC write permission can't register or unregister a code, and that a login registration takes the account write permission. */
    @Test
    fun registerCodePermissions() = runUnitTest {
        val admin = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.registeredCodeUseCases
        val user = dependency.get().getUserDependency(account = FakeData.account.copy(permissions = emptyMap())).useCases.registeredCodeUseCases
        val observed = { user.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = registeredCode.identifier) }

        user.registerCode(registeredCode = registeredCode)
        assertNull(actual = observed().first())

        admin.registerCode(registeredCode = registeredCode)
        user.unregisterCode(type = RegisteredCode.Type.NFC, identifier = registeredCode.identifier)
        assertEquals(expected = registeredCode, actual = observed().first())

        val login = RegisteredCode(identifier = "04LOGIN", instruction = RegisteredCode.Instruction.OPEN, entityType = EntityType.ACCOUNT, entityUuid = FakeData.user.uuid)
        val writer = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.NFC to Permission.WRITE)))
            .useCases
            .registeredCodeUseCases
        writer.registerCode(registeredCode = login)
        assertNull(actual = writer.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = login.identifier).first())
        val accountWriter = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.ACCOUNT to Permission.WRITE)))
            .useCases
            .registeredCodeUseCases
        accountWriter.registerCode(registeredCode = login)
        assertNull(actual = writer.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = login.identifier).first())
        admin.registerCode(registeredCode = login)
        assertEquals(expected = login, actual = writer.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = login.identifier).first())
    }
}
