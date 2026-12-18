package com.app.builder.domain.gateway.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.toUuid
import com.app.builder.data.http.PASSWORD_ONLY_USER_UUID
import com.app.builder.data.http.TAG_SECRET
import com.app.builder.data.http.TEMPORARY_PASSWORD
import com.app.builder.data.http.TEMPORARY_PIN
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.gateway.authentication.PasswordResult
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class AccountUseCasesTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.accounts = listOf(FakeData.adminAccount, FakeData.account)
    }

    /** An account allowed to read accounts but not to create or update them. */
    private val readOnlyAccount: Account = FakeData.account.copy(permissions = mapOf(PermissionType.ACCOUNT to PermissionType.ACCOUNT.readOnly))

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

    /** Verifies that an account granted to edit accounts without deleting them updates an account and does not disable it. */
    @Test
    fun disablingNeedsTheDeleteAction() = runUnitTest {
        val editor = FakeData.adminAccount.copy(permissions = mapOf(PermissionType.ACCOUNT to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.EDIT to PermissionScope.ALL)))
        val accountUseCases = dependency.get().getUserDependency(account = editor).useCases.accountUseCases

        assertEquals(expected = FakeData.account, actual = accountUseCases.updateAccount(account = FakeData.account))
        assertNull(actual = accountUseCases.updateAccount(account = FakeData.account.copy(deletedAt = FakeData.account.modifiedAt)))
    }

    /** Verifies that resetting a password returns the temporary password the server set, and fails without a connection or without write permission. */
    @Test
    fun resetPassword() = runUnitTest {
        val accountUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.accountUseCases
        assertEquals(expected = TEMPORARY_PASSWORD, actual = accountUseCases.resetPassword(userUuid = FakeData.user.uuid))

        assertNull(actual = dependency.get().getUserDependency(account = readOnlyAccount).useCases.accountUseCases.resetPassword(userUuid = FakeData.adminUser.uuid))

        ClientFlags.set { it.copy(http = false) }
        assertNull(actual = accountUseCases.resetPassword(userUuid = FakeData.user.uuid))
    }

    /** Verifies that creating a tag returns the secret the server created, masked when printed, with the account write permission alone, tells when the account can't log in with a tag, and fails without the permission, even for the own account, or without a connection. */
    @Test
    fun createTag() = runUnitTest {
        val accountUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.accountUseCases
        assertEquals(expected = TagResult.Created(secret = TAG_SECRET), actual = accountUseCases.createTag(userUuid = FakeData.user.uuid))
        assertEquals(expected = TagResult.NotAllowed, actual = accountUseCases.createTag(userUuid = PASSWORD_ONLY_USER_UUID.toUuid()!!))
        assertFalse(actual = TagResult.Created(secret = TAG_SECRET).toString().contains(other = TAG_SECRET))

        val readOnlyUseCases = dependency.get().getUserDependency(account = readOnlyAccount).useCases.accountUseCases
        assertEquals(expected = TagResult.Failed, actual = readOnlyUseCases.createTag(userUuid = readOnlyAccount.userUuid))
        val accountWriter = FakeData.account.copy(permissions = mapOf(PermissionType.ACCOUNT to PermissionType.ACCOUNT.full))
        assertEquals(expected = TagResult.Created(secret = TAG_SECRET), actual = dependency.get().getUserDependency(account = accountWriter).useCases.accountUseCases.createTag(userUuid = FakeData.adminUser.uuid))
        val nfcWriter = FakeData.account.copy(permissions = mapOf(PermissionType.NFC to PermissionType.NFC.full))
        assertEquals(expected = TagResult.Failed, actual = dependency.get().getUserDependency(account = nfcWriter).useCases.accountUseCases.createTag(userUuid = nfcWriter.userUuid))

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = TagResult.Failed, actual = accountUseCases.createTag(userUuid = FakeData.user.uuid))
    }

    /** Verifies that resetting a PIN returns the temporary PIN the server set, and fails without a connection or without write permission. */
    @Test
    fun resetPin() = runUnitTest {
        val accountUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.accountUseCases
        assertEquals(expected = TEMPORARY_PIN, actual = accountUseCases.resetPin(userUuid = FakeData.user.uuid))

        assertNull(actual = dependency.get().getUserDependency(account = readOnlyAccount).useCases.accountUseCases.resetPin(userUuid = FakeData.adminUser.uuid))

        ClientFlags.set { it.copy(http = false) }
        assertNull(actual = accountUseCases.resetPin(userUuid = FakeData.user.uuid))
    }

    /** Verifies that removing a tag succeeds for the own account even without write permission, and fails for another account without it or without a connection. */
    @Test
    fun removeTag() = runUnitTest {
        val accountUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.accountUseCases
        assertTrue(actual = accountUseCases.removeTag(userUuid = FakeData.user.uuid))

        val readOnlyUseCases = dependency.get().getUserDependency(account = readOnlyAccount).useCases.accountUseCases
        assertTrue(actual = readOnlyUseCases.removeTag(userUuid = readOnlyAccount.userUuid))
        assertFalse(actual = readOnlyUseCases.removeTag(userUuid = FakeData.adminUser.uuid))

        ClientFlags.set { it.copy(http = false) }
        assertFalse(actual = accountUseCases.removeTag(userUuid = FakeData.user.uuid))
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
}
