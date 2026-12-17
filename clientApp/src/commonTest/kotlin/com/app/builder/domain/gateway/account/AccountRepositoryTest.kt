package com.app.builder.domain.gateway.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.gateway.authentication.toAccountSchema
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class AccountRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.accounts = listOf(FakeData.adminAccount, FakeData.account)
    }

    /** An account allowed to read accounts but not to create or update them. */
    private val readOnlyAccount: Account = FakeData.account.copy(permissions = mapOf(PermissionType.ACCOUNT to Permission.READ))

    /** Verifies that syncing the accounts queues a job fetching them. */
    @Test
    fun syncAccountsQueuesGetJob() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = readOnlyAccount)

        userDependency.repositories.accountRepository.syncAccounts()

        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
        assertTrue(actual = jobs.any { it.entityType == EntityType.ACCOUNT && it.type == Job.Type.GET && it.entityUuid == null })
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

    /** Verifies that executing the accounts sync job stores the fetched accounts, under the watermark of every user with the read permission and under the user's own watermark without it. */
    @Test
    fun executeSyncAccounts() = runUnitTest {
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.ACCOUNT, type = Job.Type.GET)
        val accountDao = dependency.get().database.accountQueries

        val ownDependency = dependency.get().getUserDependency(account = FakeData.account.copy(permissions = emptyMap()))
        assertTrue(actual = ownDependency.repositories.accountRepository.executeSyncAccounts(job = job) is JobResult.Success)
        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.OWN_ACCOUNTS_LAST_SYNC_UTC, userUuid = FakeData.user.uuid))
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.ACCOUNTS_LAST_SYNC_UTC))

        val readDependency = dependency.get().getUserDependency(account = readOnlyAccount)
        assertTrue(actual = readDependency.repositories.accountRepository.executeSyncAccounts(job = job) is JobResult.Success)
        assertEquals(expected = setOf(FakeData.adminUser.uuid, FakeData.user.uuid), actual = accountDao.getAccountUserUuids().awaitAsList().toSet())
        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.ACCOUNTS_LAST_SYNC_UTC))
    }

    /** Verifies that an accounts sync whose watermark is older than the tombstone retention runs a full sync, keeping the received accounts and deleting the local accounts it didn't receive. */
    @Test
    fun executeSyncAccountsWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val accountRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .accountRepository
        val accountDao = dependency.get().database.accountQueries
        val removed = FakeData.account.copy(userUuid = uuid(), username = "removed")
        listOf(FakeData.account, removed).forEach { accountDao.upsertAccount(Account = it.toAccountSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.ACCOUNTS_LAST_SYNC_UTC) to expired) }

        val jobResult = accountRepository.executeSyncAccounts(job = Job(userUuid = Uuid.NIL, entityType = EntityType.ACCOUNT, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = mockServer.accounts.map { it.userUuid }.toSet(), actual = accountDao.getAccountUserUuids().awaitAsList().toSet())
    }

    /** Verifies that executing an account fetch job fails without a user UUID, stores the fetched account, and fails without storing anything for a user without an account. */
    @Test
    fun executeSyncAccount() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = readOnlyAccount)
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.ACCOUNT, type = Job.Type.GET)
        assertTrue(actual = userDependency.repositories.accountRepository.executeSyncAccount(job = job) is JobResult.Error)

        assertTrue(actual = userDependency.repositories.accountRepository.executeSyncAccount(job = job.copy(entityUuid = FakeData.user.uuid)) is JobResult.Success)
        assertEquals(expected = FakeData.account, actual = userDependency.useCases.accountUseCases.observeAccount(userUuid = FakeData.user.uuid).firstOrNull())

        val userUuid = uuid()
        assertTrue(actual = userDependency.repositories.accountRepository.executeSyncAccount(job = job.copy(entityUuid = userUuid)) is JobResult.Error)
        assertNull(actual = userDependency.useCases.accountUseCases.observeAccount(userUuid = userUuid).firstOrNull())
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
}
