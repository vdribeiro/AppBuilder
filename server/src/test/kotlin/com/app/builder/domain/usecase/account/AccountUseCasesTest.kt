package com.app.builder.domain.usecase.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.domain.DeviceToken
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.UserCredentials
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.authentication
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class AccountUseCasesTest: TestCase() {

    /** Verifies that an existing account can be retrieved by user UUID and updated, and that a missing one is neither found nor created. */
    @Test
    fun upsertAndGetAccount() = runServerTest {
        val accountUseCases = dependency.get()
            .useCases
            .accountUseCases

        assertEquals(expected = FakeData.account, actual = accountUseCases.getAccount(userUuid = FakeData.user.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = accountUseCases.getAccount(userUuid = uuid()))

        val updated = FakeData.account.copy(username = "renamed", permissions = mapOf(PermissionType.TASK to Permission.WRITE))
        assertEquals(expected = Outcome.Success(data = Unit), actual = accountUseCases.upsertAccount(account = updated))
        assertEquals(expected = updated, actual = accountUseCases.getAccount(userUuid = FakeData.user.uuid).successData().unstamped())

        val missing = FakeData.account.copy(userUuid = uuid(), username = "missing")
        assertEquals(expected = Outcome.NotFound, actual = accountUseCases.upsertAccount(account = missing))
        assertEquals(expected = Outcome.NotFound, actual = accountUseCases.getAccount(userUuid = missing.userUuid))
    }

    /** Verifies that updating an account saves a notification for its owner and for the users that can read accounts, and that an update of a missing account saves none. */
    @Test
    fun upsertAccountSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        val useCases = dependency.get().useCases
        val notificationsUseCases = useCases.notificationsUseCases

        assertEquals(expected = Outcome.NotFound, actual = useCases.accountUseCases.upsertAccount(account = FakeData.account.copy(userUuid = uuid(), username = "missing")))
        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).firstOrNull().orEmpty().isEmpty())

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = FakeData.account.copy(permissions = emptyMap())))
        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).firstOrNull().orEmpty().isNotEmpty())
        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.user.uuid).firstOrNull().orEmpty().isNotEmpty())
    }

    /** Verifies that disabling an account saves a notification for its owner. */
    @Test
    fun disablingAccountNotifiesItsOwner() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        val useCases = dependency.get().useCases

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = FakeData.account.copy(deletedAt = now())))
        assertTrue(actual = useCases.notificationsUseCases.observeNotifications(userUuid = FakeData.user.uuid).firstOrNull().orEmpty().isNotEmpty())
    }

    /** Verifies that updating an account leaves its password unchanged. */
    @Test
    fun upsertAccountKeepsPassword() = runServerTest {
        val useCases = dependency.get().useCases

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = FakeData.account.copy(username = "renamed")))
        assertEquals(
            expected = FakeData.account.copy(username = "renamed"),
            actual = useCases.authenticationUseCases.login(credentials = UserCredentials(username = "renamed", password = FakeData.credentials.password)).authentication().account
        )
    }

    /** Verifies that updating an account to a username already taken by another account fails. */
    @Test
    fun upsertAccountRejectsTakenUsername() = runServerTest {
        val accountUseCases = dependency.get()
            .useCases
            .accountUseCases

        assertEquals(expected = Outcome.Conflict, actual = accountUseCases.upsertAccount(account = FakeData.account.copy(username = FakeData.adminAccount.username)))
        assertEquals(expected = FakeData.account, actual = accountUseCases.getAccount(userUuid = FakeData.user.uuid).successData().unstamped())
    }

    /**
     * Verifies that disabling an account purges its user's device tokens in the same operation.
     * Registering a new one is already refused, so without this the account would keep receiving pushes on whatever it had registered before it was disabled.
     */
    @Test
    fun upsertAccountPurgesDeviceTokensOnDisable() = runServerTest {
        val useCases = dependency.get().useCases
        val accountUseCases = useCases.accountUseCases
        val deviceTokenUseCases = useCases.deviceTokenUseCases

        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = FakeData.user.uuid, registration = DeviceToken(deviceUuid = uuid(), token = "fcmToken")))
        assertEquals(expected = 1, actual = deviceTokenUseCases.getTokens(userUuid = FakeData.user.uuid).successData().size)

        // An ordinary update leaves them alone.
        assertEquals(expected = Outcome.Success(data = Unit), actual = accountUseCases.upsertAccount(account = FakeData.account.copy(username = "renamed")))
        assertEquals(expected = 1, actual = deviceTokenUseCases.getTokens(userUuid = FakeData.user.uuid).successData().size)

        assertEquals(expected = Outcome.Success(data = Unit), actual = accountUseCases.upsertAccount(account = FakeData.account.copy(deletedAt = now())))
        assertTrue(actual = deviceTokenUseCases.getTokens(userUuid = FakeData.user.uuid).successData().isEmpty())
    }

    /** Verifies that when the database fails, its read and write report [Outcome.Error] rather than a missing account. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val accountUseCases = dependency.get()
            .useCases
            .accountUseCases
        database.get().reset()

        listOf(
            "getAccount" to accountUseCases.getAccount(userUuid = FakeData.user.uuid),
            "upsertAccount" to accountUseCases.upsertAccount(account = FakeData.account)
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }
}
