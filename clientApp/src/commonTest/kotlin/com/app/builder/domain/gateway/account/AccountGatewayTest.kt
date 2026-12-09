package com.app.builder.domain.gateway.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.Account
import com.app.builder.domain.EntityType
import com.app.builder.domain.PasswordFailure
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.gateway.authentication.PasswordResult
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class AccountGatewayTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.accounts = listOf(FakeData.adminAccount, FakeData.account)
    }

    /** An account allowed to read accounts but not to create or update them. */
    private val readOnlyAccount: Account = FakeData.account.copy(permissions = mapOf(PermissionType.ACCOUNT to Permission.READ))

    /** Verifies that creating an account stores it and the user it belongs to, so both become observable. */
    @Test
    fun createAccount() = runUnitTest {
        val useCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases

        assertNull(actual = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull())

        assertEquals(expected = PasswordResult.Success(data = FakeData.account), actual = useCases.accountUseCases.createAccount(registrationForm = FakeData.registrationForm))

        assertEquals(expected = FakeData.account, actual = useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull())
        assertEquals(expected = FakeData.user, actual = useCases.userUseCases.observeUser(uuid = FakeData.user.uuid).firstOrNull())
    }

    /** Verifies that updating an account stores the updated account returned by the server. */
    @Test
    fun updateAccount() = runUnitTest {
        val accountUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.accountUseCases
        val disabled = FakeData.account.copy(deletedAt = FakeData.account.modifiedAt)

        assertEquals(expected = disabled, actual = accountUseCases.updateAccount(account = disabled))
        assertEquals(expected = disabled, actual = accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull())
    }

    /** Verifies that creating and updating an account fail without a connection, since both are online calls. */
    @Test
    fun createAndUpdateAccountOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val accountUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.accountUseCases

        assertEquals(expected = PasswordResult.Failed, actual = accountUseCases.createAccount(registrationForm = FakeData.registrationForm))
        assertNull(actual = accountUseCases.updateAccount(account = FakeData.account))
        assertNull(actual = accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull())
    }

    /** Verifies that an account without write permission can neither create nor update accounts. */
    @Test
    fun withoutWritePermission() = runUnitTest {
        val accountUseCases = dependency.get().getUserDependency(account = readOnlyAccount).useCases.accountUseCases

        assertEquals(expected = PasswordResult.Failed, actual = accountUseCases.createAccount(registrationForm = FakeData.registrationForm))
        assertNull(actual = accountUseCases.updateAccount(account = FakeData.account))
    }

    /** Verifies that creating an account with a password the server refuses reports why and stores no account. */
    @Test
    fun createAccountWithRefusedPassword() = runUnitTest {
        val accountUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.accountUseCases

        assertEquals(
            expected = PasswordResult.Refused(failure = PasswordFailure.TooShort(minLength = 10)),
            actual = accountUseCases.createAccount(registrationForm = FakeData.registrationForm.copy(password = "short"))
        )
        assertNull(actual = accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull())
    }

    /** Verifies that an account without read permission can fetch and observe only its own account. */
    @Test
    fun withoutReadPermission() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.account.copy(permissions = emptyMap()))
        val accountRepository = userDependency.repositories.accountRepository
        val accountUseCases = userDependency.useCases.accountUseCases
        val otherJob = Job(userUuid = Uuid.NIL, entityUuid = FakeData.adminUser.uuid, entityType = EntityType.ACCOUNT, type = Job.Type.GET)
        val ownJob = Job(userUuid = Uuid.NIL, entityUuid = FakeData.user.uuid, entityType = EntityType.ACCOUNT, type = Job.Type.GET)

        assertTrue(actual = accountRepository.executeSyncAccount(job = otherJob) is JobResult.Error)
        assertNull(actual = accountUseCases.observeAccount(userUuid = FakeData.adminUser.uuid).firstOrNull())

        assertTrue(actual = accountRepository.executeSyncAccount(job = ownJob) is JobResult.Success)
        assertEquals(expected = FakeData.user.uuid, actual = accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull()?.userUuid)
    }

    /** Verifies that executing an account fetch job fails without a user UUID, stores the fetched account, and succeeds without storing anything for a user without an account. */
    @Test
    fun executeSyncAccount() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = readOnlyAccount)
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.ACCOUNT, type = Job.Type.GET)
        assertTrue(actual = userDependency.repositories.accountRepository.executeSyncAccount(job = job) is JobResult.Error)

        assertTrue(actual = userDependency.repositories.accountRepository.executeSyncAccount(job = job.copy(entityUuid = FakeData.user.uuid)) is JobResult.Success)
        assertEquals(expected = FakeData.account, actual = userDependency.useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull())

        val userUuid = uuid()
        assertTrue(actual = userDependency.repositories.accountRepository.executeSyncAccount(job = job.copy(entityUuid = userUuid)) is JobResult.Success)
        assertNull(actual = userDependency.useCases.accountUseCases.observeAccount(userUuid = userUuid).firstOrNull())
    }

    /** Verifies that observing the accounts queues a job syncing them. */
    @Test
    fun observeAccountsQueuesSync() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = readOnlyAccount)

        userDependency.useCases.accountUseCases.observeAccounts().firstOrNull()

        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
        assertTrue(actual = jobs.any { it.entityType == EntityType.ACCOUNT && it.type == Job.Type.GET && it.entityUuid == null })
    }

    /** Verifies that observing the accounts gives every stored account with the read permission, and only the current user's own account without it. */
    @Test
    fun observeAccounts() = runUnitTest {
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.ACCOUNT, type = Job.Type.GET)
        val readDependency = dependency.get().getUserDependency(account = readOnlyAccount)
        assertTrue(actual = readDependency.repositories.accountRepository.executeSyncAccounts(job = job) is JobResult.Success)

        assertEquals(
            expected = setOf(FakeData.adminUser.uuid, FakeData.user.uuid),
            actual = readDependency.useCases.accountUseCases.observeAccounts().firstOrNull()?.map { it.userUuid }?.toSet()
        )

        val ownDependency = dependency.get().getUserDependency(account = FakeData.account.copy(permissions = emptyMap()))
        assertEquals(expected = listOf(FakeData.user.uuid), actual = ownDependency.useCases.accountUseCases.observeAccounts().firstOrNull()?.map { it.userUuid })
    }

    /** Verifies that syncing the accounts queues a job fetching them. */
    @Test
    fun syncAccountsQueuesGetJob() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = readOnlyAccount)

        userDependency.repositories.accountRepository.syncAccounts()

        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
        assertTrue(actual = jobs.any { it.entityType == EntityType.ACCOUNT && it.type == Job.Type.GET && it.entityUuid == null })
    }

    /** Verifies that executing the accounts sync job stores every account and saves the watermark, while an account without read permission stores only its own. */
    @Test
    fun executeSyncAccounts() = runUnitTest {
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.ACCOUNT, type = Job.Type.GET)
        val accountDao = dependency.get().database.accountQueries

        val ownDependency = dependency.get().getUserDependency(account = FakeData.account.copy(permissions = emptyMap()))
        assertTrue(actual = ownDependency.repositories.accountRepository.executeSyncAccounts(job = job) is JobResult.Success)
        assertEquals(expected = listOf(FakeData.user.uuid), actual = accountDao.getAccountUserUuids().awaitAsList())
        assertNull(actual = AppFile.Sync.watermark(key = AppFile.Sync.Key.ACCOUNTS_LAST_SYNC_UTC))

        val readDependency = dependency.get().getUserDependency(account = readOnlyAccount)
        assertTrue(actual = readDependency.repositories.accountRepository.executeSyncAccounts(job = job) is JobResult.Success)
        assertEquals(expected = setOf(FakeData.adminUser.uuid, FakeData.user.uuid), actual = accountDao.getAccountUserUuids().awaitAsList().toSet())
        assertNotNull(actual = AppFile.Sync.watermark(key = AppFile.Sync.Key.ACCOUNTS_LAST_SYNC_UTC))
    }

    /** Verifies that syncing an account queues a job fetching it for the current user's own account, and none for another user's account without the read permission. */
    @Test
    fun syncAccount() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.account.copy(permissions = emptyMap()))

        userDependency.repositories.accountRepository.syncAccount(userUuid = FakeData.user.uuid)
        userDependency.repositories.accountRepository.syncAccount(userUuid = FakeData.adminUser.uuid)

        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList().filter { it.entityType == EntityType.ACCOUNT && it.type == Job.Type.GET }
        assertEquals(expected = listOf(FakeData.user.uuid), actual = jobs.map { it.entityUuid })
    }
}
