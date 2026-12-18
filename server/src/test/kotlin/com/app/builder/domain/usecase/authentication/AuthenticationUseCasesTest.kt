package com.app.builder.domain.usecase.authentication

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.selectAll
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.createVerifier
import com.app.builder.core.security.hashRefreshToken
import com.app.builder.core.security.hashTagSecret
import com.app.builder.core.security.uuid
import com.app.builder.data.database.create
import com.app.builder.data.database.reset
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.database.table.UserSessionTable
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier
import com.app.builder.domain.authentication.BearerToken
import com.app.builder.domain.authentication.PasswordChange
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.authentication.PinChange
import com.app.builder.domain.authentication.PinFailure
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.TemporaryPasswordChange
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.UserAccess
import com.app.builder.domain.permission.getAccess
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registeredcode.RegisteredCodeCheck
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class AuthenticationUseCasesTest: TestCase() {

    /**
     * Creates the registration form of a user without permissions whose account can log in with its password and with a tag.
     *
     * @param username The username of the account.
     * @return The registration form.
     */
    private fun tagForm(username: String): RegistrationForm = FakeData.registrationForm(username = username, permissions = emptyMap())
        .let { it.copy(account = it.account.copy(loginMethods = setOf(LoginMethod.PASSWORD, LoginMethod.TAG))) }

    /** Verifies that a registered account can log in with correct credentials and is rejected with wrong ones, and that registering opens no session. */
    @Test
    fun registerLogin() = runServerTest {
        database.get().reset()
        database.get().create()

        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases

        assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = FakeData.credentials))

        val registerResult = authenticationUseCases.register(registrationForm = FakeData.registrationForm)
        assertEquals(expected = RegisterOutcome.Success, actual = registerResult)

        val loginResult = assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = FakeData.credentials)).authentication
        assertEquals(expected = FakeData.user, actual = loginResult.user)
        assertEquals(expected = FakeData.account, actual = loginResult.account)

        assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = UserCredentials(username = FakeData.credentials.username, password = "wrong_password")))
    }

    /** Verifies that registering is rejected when the user already has an account, the username is taken, or the account belongs to another user. */
    @Test
    fun registerConflicts() = runServerTest {
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases

        assertEquals(expected = RegisterOutcome.Conflict, actual = authenticationUseCases.register(registrationForm = FakeData.registrationForm.copy(account = FakeData.account.copy(username = "another_username"))))

        val form = FakeData.registrationForm(username = FakeData.account.username, permissions = emptyMap())
        assertEquals(expected = RegisterOutcome.Conflict, actual = authenticationUseCases.register(registrationForm = form))
        assertEquals(expected = RegisterOutcome.Invalid, actual = authenticationUseCases.register(registrationForm = form.copy(account = form.account.copy(userUuid = uuid(), username = "new_username"))))
        assertEquals(expected = Outcome.NotFound, actual = dependency.get().useCases.userUseCases.getUser(uuid = form.user.uuid))
    }

    /** Verifies that registering with an empty, blank, too short or too long password is invalid and stores neither the user nor the account, while the shortest and longest allowed passwords are accepted. */
    @Test
    fun registerRejectsInvalidPassword() = runServerTest {
        val useCases = dependency.get().useCases
        val form = FakeData.registrationForm(username = "invalid_password", permissions = emptyMap())

        val minLength = ServerConfigs.value.minPasswordLength
        listOf("", " ".repeat(n = minLength), "a".repeat(n = minLength - 1)).forEach { password ->
            assertEquals(expected = RegisterOutcome.InvalidPassword(failure = PasswordFailure.TooShort(minLength = minLength)), actual = useCases.authenticationUseCases.register(registrationForm = form.copy(password = password)))
        }
        listOf("a".repeat(n = 73), "é".repeat(n = 37)).forEach { password ->
            assertEquals(expected = RegisterOutcome.InvalidPassword(failure = PasswordFailure.TooLong), actual = useCases.authenticationUseCases.register(registrationForm = form.copy(password = password)))
        }
        assertEquals(expected = Outcome.NotFound, actual = useCases.userUseCases.getUser(uuid = form.user.uuid))
        assertEquals(expected = Outcome.NotFound, actual = useCases.accountUseCases.getAccount(userUuid = form.user.uuid))

        assertEquals(expected = RegisterOutcome.Success, actual = useCases.authenticationUseCases.register(registrationForm = form.copy(password = "a".repeat(n = minLength))))
        val longest = FakeData.registrationForm(username = "longest_password", permissions = emptyMap()).copy(password = "a".repeat(n = 72))
        assertEquals(expected = RegisterOutcome.Success, actual = useCases.authenticationUseCases.register(registrationForm = longest))
        assertIs<LoginOutcome.Success>(value = useCases.authenticationUseCases.login(credentials = longest.credentials))
    }

    /** Verifies that the minimum password length follows the server configs. */
    @Test
    fun registerFollowsMinPasswordLength() = runServerTest {
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "configured_password", permissions = emptyMap()).copy(password = "a".repeat(n = 20))

        ServerConfigs.set { it.copy(minPasswordLength = 21) }
        assertEquals(expected = RegisterOutcome.InvalidPassword(failure = PasswordFailure.TooShort(minLength = 21)), actual = authenticationUseCases.register(registrationForm = form))
        ServerConfigs.set { it.copy(minPasswordLength = 20) }
        assertEquals(expected = RegisterOutcome.Success, actual = authenticationUseCases.register(registrationForm = form))
    }

    /** Verifies that registering an account for an existing user stores the account but leaves the user unchanged. */
    @Test
    fun registerKeepsExistingUser() = runServerTest {
        val useCases = dependency.get().useCases
        val form = FakeData.registrationForm(username = "existing_user", permissions = emptyMap())
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.userUseCases.upsertUser(user = form.user))

        assertEquals(expected = RegisterOutcome.Success, actual = useCases.authenticationUseCases.register(registrationForm = form.copy(user = form.user.copy(name = "Overwritten"))))
        assertEquals(expected = form.user, actual = useCases.userUseCases.getUser(uuid = form.user.uuid).successData().unstamped())
    }

    /** Verifies that logging out with a valid refresh token succeeds and an invalid one is rejected. */
    @Test
    fun logout() = runServerTest {
        val result = seedUser(registrationForm = FakeData.registrationForm(username = "logout_user", permissions = emptyMap()))
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases

        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.logout(refreshToken = "invalid_refresh_token"))
        assertEquals(expected = Outcome.Success(data = result.user.uuid), actual = authenticationUseCases.logout(refreshToken = result.bearer.refreshToken))
    }

    /** Verifies that a disabled account cannot log in again, but may still refresh the session it already held. */
    @Test
    fun disabledAccountCannotLoginButKeepsRefreshing() = runServerTest {
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "disabled_user", permissions = emptyMap())
        val result = seedUser(registrationForm = form)

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(deletedAt = now())))

        // The password still verifies, so only the disabled flag stands between the account and a brand new session.
        assertEquals(expected = LoginOutcome.Disabled, actual = authenticationUseCases.login(credentials = form.credentials))
        // The session it already had survives, since what the account may do with it is narrowed per request rather than by cutting the session.
        assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = result.bearer.refreshToken))
    }

    /** Verifies that refreshing the session of a disabled account never moves its expiry past [ServerConfigs.deletedAccountSessionValidity] after the deletion, and is rejected once that time is over. */
    @Test
    fun disabledAccountSessionEndsAfterDeletedAccountSessionValidity() = runServerTest {
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val validity = 60_000L
        ServerConfigs.set { it.copy(deletedAccountSessionValidity = validity) }

        suspend fun sessionExpiry(): Instant? = database.get().safeTransaction {
            UserSessionTable.selectAll()
                .where { UserSessionTable.userUuid eq FakeData.user.uuid }
                .firstOrNull()
                ?.get(UserSessionTable.expiresAt)
        }.getOrNull()

        val deletedAt = now()
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = FakeData.account.copy(deletedAt = deletedAt)))
        val bearer = assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken)).data
        assertEquals(expected = deletedAt + validity.milliseconds, actual = sessionExpiry())

        val expiredDeletedAt = now() - (validity * 2).milliseconds
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = FakeData.account.copy(deletedAt = expiredDeletedAt)))
        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = bearer.refreshToken))
        assertEquals(expected = null, actual = sessionExpiry())
    }

    /** Verifies that refreshing tokens with a valid refresh token succeeds and an invalid one is rejected. */
    @Test
    fun refreshTokens() = runServerTest {
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases

        assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken))
        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = "invalid_refresh_token"))
    }

    /** Verifies that refreshing rotates the refresh token, so the new one keeps working and, once the grace period is over, the consumed one is rejected. */
    @Test
    fun refreshTokensRotatesTheRefreshToken() = runServerTest {
        ServerConfigs.set { it.copy(refreshTokenGracePeriod = 0L) }
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases

        val bearer = assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken)).data
        assertNotEquals(illegal = bearerToken.refreshToken, actual = bearer.refreshToken)

        assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearer.refreshToken))
        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken))
    }

    /** Verifies that within the grace period the consumed refresh token still refreshes, rotating the session once more so the refresh token issued in between stops working. */
    @Test
    fun refreshTokensAcceptsThePreviousRefreshTokenWithinTheGracePeriod() = runServerTest {
        ServerConfigs.set { it.copy(refreshTokenGracePeriod = 60_000L) }
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases

        val rotated = assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken)).data
        val replayed = assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken)).data

        assertNotEquals(illegal = rotated.refreshToken, actual = replayed.refreshToken)
        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = rotated.refreshToken))
        assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = replayed.refreshToken))
    }

    /** Verifies that a previous refresh token presented after the grace period ends the session for its current refresh token too. */
    @Test
    fun reusedRefreshTokenRevokesSession() = runServerTest {
        ServerConfigs.set { it.copy(refreshTokenGracePeriod = 0L) }
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases

        val rotated = assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken)).data
        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken))

        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = rotated.refreshToken))
    }

    /** Verifies that sessions store the hash of their refresh token rather than the token itself, across login and rotation. */
    @Test
    fun refreshTokensAreStoredHashed() = runServerTest {
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases

        suspend fun storedRefreshToken(): String? = database.get().safeTransaction {
            UserSessionTable.selectAll()
                .where { UserSessionTable.userUuid eq FakeData.user.uuid }
                .firstOrNull()
                ?.get(UserSessionTable.refreshToken)
        }.getOrNull()

        assertEquals(expected = hashRefreshToken(refreshToken = bearerToken.refreshToken), actual = storedRefreshToken())

        val rotated = assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken)).data
        assertEquals(expected = hashRefreshToken(refreshToken = rotated.refreshToken), actual = storedRefreshToken())
    }

    /** Verifies that a session can be logged out with its previous refresh token within the grace period, ending it for its current refresh token too. */
    @Test
    fun logoutAcceptsThePreviousRefreshTokenWithinTheGracePeriod() = runServerTest {
        ServerConfigs.set { it.copy(refreshTokenGracePeriod = 60_000L) }
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases

        val rotated = assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken)).data

        assertEquals(expected = Outcome.Success(data = FakeData.user.uuid), actual = authenticationUseCases.logout(refreshToken = bearerToken.refreshToken))
        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = rotated.refreshToken))
    }

    /** Verifies that changing the password makes the new one log in instead of the current one, keeps the session that changed it and invalidates the other sessions of the account. */
    @Test
    fun changePassword() = runServerTest {
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases
        val form = FakeData.registrationForm(username = "change_password_user", permissions = emptyMap())
        val session = seedUser(registrationForm = form)
        val otherSession = assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = form.credentials)).authentication
        val newCredentials = UserCredentials(username = form.account.username, password = "new_password")

        val passwordChange = PasswordChange(refreshToken = session.bearer.refreshToken, currentPassword = form.password, newPassword = newCredentials.password)
        assertEquals(expected = PasswordChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePassword(passwordChange = passwordChange))

        assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = form.credentials))
        assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = newCredentials))
        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = otherSession.bearer.refreshToken))
        assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = session.bearer.refreshToken))
    }

    /** Verifies that a password change is refused with a wrong current password or a blank, too short or too long new one, and rejected with an unknown refresh token, an expired session or a disabled account, leaving the password unchanged. */
    @Test
    fun changePasswordFailures() = runServerTest {
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "change_password_failures_user", permissions = emptyMap())
        val session = seedUser(registrationForm = form)
        val passwordChange = PasswordChange(refreshToken = session.bearer.refreshToken, currentPassword = form.password, newPassword = "new_password")

        val maxAttempts = ServerConfigs.value.maxPasswordAttempts
        assertEquals(
            expected = PasswordChangeOutcome.InvalidPassword(failure = PasswordFailure.WrongPassword(remainingAttempts = maxAttempts - 1)),
            actual = authenticationUseCases.changePassword(passwordChange = passwordChange.copy(currentPassword = "wrong_password"))
        )
        val minLength = ServerConfigs.value.minPasswordLength
        listOf(" ", "a".repeat(n = minLength - 1)).forEach { newPassword ->
            assertEquals(expected = PasswordChangeOutcome.InvalidPassword(failure = PasswordFailure.TooShort(minLength = minLength)), actual = authenticationUseCases.changePassword(passwordChange = passwordChange.copy(newPassword = newPassword)))
        }
        assertEquals(expected = PasswordChangeOutcome.InvalidPassword(failure = PasswordFailure.TooLong), actual = authenticationUseCases.changePassword(passwordChange = passwordChange.copy(newPassword = "a".repeat(n = 73))))
        assertEquals(expected = PasswordChangeOutcome.Rejected, actual = authenticationUseCases.changePassword(passwordChange = passwordChange.copy(refreshToken = "invalid_refresh_token")))

        ServerConfigs.set { it.copy(refreshTokenValidity = -1_000L) }
        val expiredSession = assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = form.credentials)).authentication
        assertEquals(expected = PasswordChangeOutcome.Rejected, actual = authenticationUseCases.changePassword(passwordChange = passwordChange.copy(refreshToken = expiredSession.bearer.refreshToken)))

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(deletedAt = now())))
        assertEquals(expected = PasswordChangeOutcome.Rejected, actual = authenticationUseCases.changePassword(passwordChange = passwordChange))

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account))
        assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = form.credentials))
    }

    /** Verifies that a session is ended by its last allowed wrong current password, that each earlier one reports the attempts left, that blank new passwords are not counted, and that the account's other sessions and its password are left as they were. */
    @Test
    fun changePasswordEndsSessionAfterMaxAttempts() = runServerTest {
        ServerConfigs.set { it.copy(maxPasswordAttempts = 3) }
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "change_password_attempts_user", permissions = emptyMap())
        val session = seedUser(registrationForm = form)
        val otherSession = assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = form.credentials)).authentication
        val passwordChange = PasswordChange(refreshToken = session.bearer.refreshToken, currentPassword = "wrong_password", newPassword = "new_password")

        val tooShort = PasswordChangeOutcome.InvalidPassword(failure = PasswordFailure.TooShort(minLength = ServerConfigs.value.minPasswordLength))
        repeat(times = 5) { assertEquals(expected = tooShort, actual = authenticationUseCases.changePassword(passwordChange = passwordChange.copy(newPassword = " "))) }
        listOf(2, 1).forEach { remainingAttempts ->
            assertEquals(
                expected = PasswordChangeOutcome.InvalidPassword(failure = PasswordFailure.WrongPassword(remainingAttempts = remainingAttempts)),
                actual = authenticationUseCases.changePassword(passwordChange = passwordChange)
            )
        }
        assertEquals(expected = PasswordChangeOutcome.Rejected, actual = authenticationUseCases.changePassword(passwordChange = passwordChange))

        assertEquals(expected = PasswordChangeOutcome.Rejected, actual = authenticationUseCases.changePassword(passwordChange = passwordChange.copy(currentPassword = form.password)))
        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = session.bearer.refreshToken))
        assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = otherSession.bearer.refreshToken))
        assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = form.credentials))
    }

    /** Verifies that a username, known or not, is locked once its failed logins reach the maximum, refusing even the right password, and is unlocked once the lock duration passes. */
    @Test
    fun loginLocksAfterMaxAttempts() = runServerTest {
        ServerConfigs.set { it.copy(maxLoginAttempts = 3, loginLockDuration = 60_000L) }
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val wrong = UserCredentials(username = FakeData.credentials.username, password = "wrong_password")
        val unknown = UserCredentials(username = "unknown_user", password = "wrong_password")

        listOf(wrong, unknown).forEach { credentials ->
            repeat(times = 3) { assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = credentials)) }
            assertEquals(expected = LoginOutcome.Locked, actual = authenticationUseCases.login(credentials = credentials))
        }
        assertEquals(expected = LoginOutcome.Locked, actual = authenticationUseCases.login(credentials = FakeData.credentials))

        ServerConfigs.set { it.copy(loginLockDuration = 0L) }
        assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = FakeData.credentials))
    }

    /** Verifies that a successful login clears the failed logins counted for its username. */
    @Test
    fun loginSuccessClearsFailures() = runServerTest {
        ServerConfigs.set { it.copy(maxLoginAttempts = 3, loginLockDuration = 60_000L) }
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val wrong = UserCredentials(username = FakeData.credentials.username, password = "wrong_password")

        repeat(times = 2) { assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = wrong)) }
        assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = FakeData.credentials))
        repeat(times = 2) { assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = wrong)) }
        assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = FakeData.credentials))
    }

    /** Verifies that a successful password change clears the wrong current passwords counted for the session. */
    @Test
    fun changePasswordSuccessResetsAttempts() = runServerTest {
        ServerConfigs.set { it.copy(maxPasswordAttempts = 2) }
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "change_password_reset_user", permissions = emptyMap())
        val session = seedUser(registrationForm = form)
        val wrong = PasswordChange(refreshToken = session.bearer.refreshToken, currentPassword = "wrong_password", newPassword = "new_password")

        val wrongPassword = PasswordChangeOutcome.InvalidPassword(failure = PasswordFailure.WrongPassword(remainingAttempts = 1))
        assertEquals(expected = wrongPassword, actual = authenticationUseCases.changePassword(passwordChange = wrong))
        assertEquals(expected = PasswordChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePassword(passwordChange = wrong.copy(currentPassword = form.password)))
        assertEquals(expected = wrongPassword, actual = authenticationUseCases.changePassword(passwordChange = wrong))
        assertEquals(expected = PasswordChangeOutcome.Rejected, actual = authenticationUseCases.changePassword(passwordChange = wrong))
    }

    @Test
    fun databaseFailureIsAnErrorNotARejection() = runServerTest {
        val authenticationUseCases = dependency.get()
            .useCases
            .authenticationUseCases
        database.get().reset()

        assertEquals(expected = LoginOutcome.Error, actual = authenticationUseCases.login(credentials = FakeData.credentials))
        assertEquals(expected = Outcome.Error, actual = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken))
        assertEquals(expected = Outcome.Error, actual = authenticationUseCases.logout(refreshToken = bearerToken.refreshToken))
        assertEquals(
            expected = PasswordChangeOutcome.Error,
            actual = authenticationUseCases.changePassword(passwordChange = PasswordChange(refreshToken = bearerToken.refreshToken, currentPassword = FakeData.credentials.password, newPassword = "new_password"))
        )
    }

    /** Verifies that a refreshed access token carries the account's current stored permissions and deleted state rather than those it was first issued with. */
    @Test
    fun refreshTokensReflectsCurrentAccess() = runServerTest {
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases

        val updatedAccount = FakeData.account.copy(permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full), deletedAt = now())
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = updatedAccount))

        val bearer = assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = bearerToken.refreshToken)).data
        val payload = createVerifier().verify(bearer.accessToken)
        assertEquals(expected = FakeData.user.uuid.toString(), actual = payload.subject)
        assertEquals(expected = UserAccess(permissions = updatedAccount.permissions, deletedAt = updatedAccount.deletedAt), actual = payload.getAccess())
    }

    /** Verifies that a reset ends every session of the account and clears the lock of its username, and that its temporary password opens no session but asks for its replacement. */
    @Test
    fun resetPasswordEndsSessionsAndAsksForAChange() = runServerTest {
        ServerConfigs.set { it.copy(maxLoginAttempts = 3, loginLockDuration = 60_000L) }
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "reset_user", permissions = emptyMap())
        val session = seedUser(registrationForm = form)
        val wrong = UserCredentials(username = form.account.username, password = "wrong_password")
        repeat(times = 3) { authenticationUseCases.login(credentials = wrong) }
        assertEquals(expected = LoginOutcome.Locked, actual = authenticationUseCases.login(credentials = form.credentials))

        val reset = assertIs<PasswordResetOutcome.Success>(value = authenticationUseCases.resetPassword(userUuid = form.user.uuid))
        assertEquals(expected = form.user.uuid, actual = reset.userUuid)
        assertTrue(actual = reset.temporaryPassword.length >= maxOf(12, ServerConfigs.value.minPasswordLength))
        assertTrue(actual = reset.temporaryPassword.none { it in "0Oo1IlL" })
        assertFalse(actual = reset.toString().contains(other = reset.temporaryPassword))

        assertEquals(expected = Outcome.Rejected, actual = authenticationUseCases.refreshTokens(refreshToken = session.bearer.refreshToken))
        assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = form.credentials))
        assertEquals(expected = LoginOutcome.PasswordChangeRequired, actual = authenticationUseCases.login(credentials = UserCredentials(username = form.credentials.username, password = reset.temporaryPassword)))
        assertEquals(expected = 0L, actual = database.get().safeTransaction { UserSessionTable.selectAll().where { UserSessionTable.userUuid eq form.user.uuid }.count() }.getOrThrow())
    }

    /** Verifies that resetting the password of a user without an account is not found. */
    @Test
    fun resetPasswordWithoutAccount() = runServerTest {
        assertEquals(expected = PasswordResetOutcome.NotFound, actual = dependency.get().useCases.authenticationUseCases.resetPassword(userUuid = uuid()))
    }

    /** Verifies that replacing the temporary password logs in with the new one only, and that it cannot be replaced twice. */
    @Test
    fun changeTemporaryPassword() = runServerTest {
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "temporary_user", permissions = emptyMap())
        seedUser(registrationForm = form)
        val temporaryPassword = assertIs<PasswordResetOutcome.Success>(value = authenticationUseCases.resetPassword(userUuid = form.user.uuid)).temporaryPassword
        val change = TemporaryPasswordChange(username = form.account.username, temporaryPassword = temporaryPassword, newPassword = "a_new_password")

        assertEquals(expected = TemporaryPasswordChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changeTemporaryPassword(temporaryPasswordChange = change))
        assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = UserCredentials(username = form.credentials.username, password = "a_new_password")))
        assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = UserCredentials(username = form.credentials.username, password = temporaryPassword)))
        assertEquals(expected = TemporaryPasswordChangeOutcome.Rejected, actual = authenticationUseCases.changeTemporaryPassword(temporaryPasswordChange = change.copy(temporaryPassword = "a_new_password", newPassword = "another_password")))
        assertFalse(actual = change.toString().contains(other = temporaryPassword))
    }

    /** Verifies that a temporary password is refused once expired, both to log in and to be replaced. */
    @Test
    fun expiredTemporaryPasswordIsRejected() = runServerTest {
        ServerConfigs.set { it.copy(temporaryPasswordValidity = -1_000L) }
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "expired_temporary_user", permissions = emptyMap())
        seedUser(registrationForm = form)
        val temporaryPassword = assertIs<PasswordResetOutcome.Success>(value = authenticationUseCases.resetPassword(userUuid = form.user.uuid)).temporaryPassword

        assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = UserCredentials(username = form.credentials.username, password = temporaryPassword)))
        val change = TemporaryPasswordChange(username = form.account.username, temporaryPassword = temporaryPassword, newPassword = "a_new_password")
        assertEquals(expected = TemporaryPasswordChangeOutcome.Rejected, actual = authenticationUseCases.changeTemporaryPassword(temporaryPasswordChange = change))
    }

    /** Verifies that replacing a temporary password refuses an invalid new password, a wrong temporary password counted as a failed login, a password that is not temporary, a disabled account and a locked username. */
    @Test
    fun changeTemporaryPasswordFailures() = runServerTest {
        ServerConfigs.set { it.copy(maxLoginAttempts = 3, loginLockDuration = 60_000L) }
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "temporary_failures_user", permissions = emptyMap())
        seedUser(registrationForm = form)

        val notTemporary = TemporaryPasswordChange(username = form.account.username, temporaryPassword = form.password, newPassword = "a_new_password")
        assertEquals(expected = TemporaryPasswordChangeOutcome.Rejected, actual = authenticationUseCases.changeTemporaryPassword(temporaryPasswordChange = notTemporary))

        val temporaryPassword = assertIs<PasswordResetOutcome.Success>(value = authenticationUseCases.resetPassword(userUuid = form.user.uuid)).temporaryPassword
        val change = TemporaryPasswordChange(username = form.account.username, temporaryPassword = temporaryPassword, newPassword = "a_new_password")
        assertEquals(
            expected = TemporaryPasswordChangeOutcome.InvalidPassword(failure = PasswordFailure.TooShort(minLength = ServerConfigs.value.minPasswordLength)),
            actual = authenticationUseCases.changeTemporaryPassword(temporaryPasswordChange = change.copy(newPassword = "short"))
        )

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(deletedAt = now(), modifiedAt = now())))
        assertEquals(expected = TemporaryPasswordChangeOutcome.Disabled, actual = authenticationUseCases.changeTemporaryPassword(temporaryPasswordChange = change))

        repeat(times = 3) {
            assertEquals(expected = TemporaryPasswordChangeOutcome.Rejected, actual = authenticationUseCases.changeTemporaryPassword(temporaryPasswordChange = change.copy(temporaryPassword = "wrong_password")))
        }
        assertEquals(expected = TemporaryPasswordChangeOutcome.Locked, actual = authenticationUseCases.changeTemporaryPassword(temporaryPasswordChange = change))
        assertEquals(expected = LoginOutcome.Locked, actual = authenticationUseCases.login(credentials = UserCredentials(username = form.credentials.username, password = temporaryPassword)))
    }

    /** Verifies that a created tag logs in without a PIN, that its secret is stored hashed, and that a wrong secret, an account without a tag, an unknown account, a replaced tag and a removed tag are rejected. */
    @Test
    fun loginWithTag() = runServerTest {
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val form = tagForm(username = "tag_user")
        seedUser(registrationForm = form)
        val userUuid = form.user.uuid

        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = "no_tag")))
        assertEquals(expected = Outcome.NotFound, actual = authenticationUseCases.createTag(userUuid = uuid()))
        val secret = authenticationUseCases.createTag(userUuid = userUuid).successData()
        val storedHash = database.get().safeTransaction {
            UserAccountTable.selectAll().where { UserAccountTable.userUuid eq userUuid }.first()[UserAccountTable.tagHash]
        }.getOrThrow()
        assertEquals(expected = hashTagSecret(secret = secret), actual = storedHash)
        assertNotEquals(illegal = secret, actual = storedHash)

        val login = assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = secret))).authentication
        assertEquals(expected = form.user, actual = login.user)
        assertTrue(actual = login.account.tagCreatedAt != null)
        assertIs<Outcome.Success<BearerToken>>(value = authenticationUseCases.refreshTokens(refreshToken = login.bearer.refreshToken))

        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = "wrong_secret")))
        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = uuid(), secret = secret)))

        val newSecret = authenticationUseCases.createTag(userUuid = userUuid).successData()
        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = secret)))
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = newSecret)))

        assertEquals(expected = Outcome.Success(data = Unit), actual = authenticationUseCases.deleteTag(userUuid = userUuid))
        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = newSecret)))
        assertEquals(expected = Outcome.NotFound, actual = authenticationUseCases.deleteTag(userUuid = uuid()))
        assertFalse(actual = TagLogin(userUuid = userUuid, secret = newSecret, pin = "123456").toString().let { it.contains(other = newSecret) || it.contains(other = "123456") })
    }

    /** Verifies that, while registered codes are on, an account with a registered tag only logs in with that tag, that a login away from the place of the tag or at an unknown place tells so, and that the account logs in with any tag again once the registration is deleted. */
    @Test
    fun loginWithRegisteredTag() = runServerTest {
        ServerFlags.set { it.copy(registeredCodes = true) }
        ServerConfigs.set { it.copy(registeredCodeRadius = 100) }
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = tagForm(username = "registered_tag_user")
        seedUser(registrationForm = form)
        val secret = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        val tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret)
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin))

        val registeredCode = RegisteredCode(identifier = "04LOGIN", instruction = RegisteredCode.Instruction.OPEN, entityType = EntityType.ACCOUNT, entityUuid = form.user.uuid)
        useCases.registeredCodeUseCases.upsertRegisteredCode(registeredCode = registeredCode).successData()
        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04COPY")))
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04LOGIN")))

        useCases.registeredCodeUseCases.upsertRegisteredCode(registeredCode = registeredCode.copy(latitude = 38.7223, longitude = -9.1393)).successData()
        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04COPY", latitude = 38.7227, longitude = -9.1393)))
        assertEquals(expected = RegisteredCodeCheck.LOCATION_UNKNOWN, actual = assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04LOGIN"))).check)
        assertEquals(expected = RegisteredCodeCheck.OUT_OF_PLACE, actual = assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04LOGIN", latitude = 38.7323, longitude = -9.1393))).check)
        assertEquals(expected = RegisteredCodeCheck.PASSED, actual = assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04LOGIN", latitude = 38.7227, longitude = -9.1393))).check)

        ServerFlags.set { it.copy(registeredCodes = false) }
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        ServerFlags.set { it.copy(registeredCodes = true) }
        useCases.registeredCodeUseCases.upsertRegisteredCode(registeredCode = registeredCode.copy(deletedAt = now())).successData()
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
    }

    /** Verifies that a set PIN is required by the tag login, that wrong PINs tell the attempts left and lock the tag login, even for the right PIN, and that a password login unlocks it. */
    @Test
    fun loginWithTagAndPin() = runServerTest {
        ServerConfigs.set { it.copy(maxPinAttempts = 3) }
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val form = tagForm(username = "tag_pin_user")
        val session = seedUser(registrationForm = form)
        val secret = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        val tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret)

        val pinChange = PinChange(refreshToken = session.bearer.refreshToken, pin = "123456")
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = pinChange))
        assertEquals(expected = TagLoginOutcome.InvalidPin(failure = PinFailure.Required), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        assertEquals(expected = TagLoginOutcome.InvalidPin(failure = PinFailure.WrongPin(remainingAttempts = 2)), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = "000000")))
        val login = assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = "123456"))).authentication
        assertTrue(actual = login.account.pinSetAt != null)

        assertEquals(expected = TagLoginOutcome.InvalidPin(failure = PinFailure.WrongPin(remainingAttempts = 2)), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = "000000")))
        assertEquals(expected = TagLoginOutcome.InvalidPin(failure = PinFailure.WrongPin(remainingAttempts = 1)), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = "000000")))
        assertEquals(expected = TagLoginOutcome.Locked, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = "000000")))
        assertEquals(expected = TagLoginOutcome.Locked, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = "123456")))

        assertIs<LoginOutcome.Success>(value = authenticationUseCases.login(credentials = form.credentials))
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = "123456")))

        val removal = pinChange.copy(currentPin = "123456", pin = null)
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = removal))
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
    }

    /** Verifies that removing the tag removes the PIN with it, so that a new tag logs in without one, while replacing the tag keeps the PIN. */
    @Test
    fun deleteTagRemovesThePin() = runServerTest {
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = tagForm(username = "tag_pin_removal_user")
        val session = seedUser(registrationForm = form)
        authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = PinChange(refreshToken = session.bearer.refreshToken, pin = "123456")))

        val replaced = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        assertEquals(expected = TagLoginOutcome.InvalidPin(failure = PinFailure.Required), actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = form.user.uuid, secret = replaced)))

        assertEquals(expected = Outcome.Success(data = Unit), actual = authenticationUseCases.deleteTag(userUuid = form.user.uuid))
        assertEquals(expected = null, actual = useCases.accountUseCases.getAccount(userUuid = form.user.uuid).successData().pinSetAt)
        val secret = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret)))
    }

    /** Verifies that a minimum tier of PIN refuses the tag login while the account has no PIN, and refuses the removal of the PIN once set. */
    @Test
    fun minTagLoginTierRequiresPin() = runServerTest {
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = tagForm(username = "tag_tier_user")
        val session = seedUser(registrationForm = form)
        val secret = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        val tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret)
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(minTagLoginTier = TagLoginTier.PIN, modifiedAt = now())))
        assertEquals(expected = TagLoginTier.PIN, actual = useCases.accountUseCases.getAccount(userUuid = form.user.uuid).successData().minTagLoginTier)

        assertEquals(expected = TagLoginOutcome.InvalidPin(failure = PinFailure.NotSet), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        val pinChange = PinChange(refreshToken = session.bearer.refreshToken, pin = "654321")
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = pinChange))
        assertEquals(expected = PinChangeOutcome.InvalidPin(failure = PinFailure.RequiredByTier), actual = authenticationUseCases.changePin(pinChange = pinChange.copy(pin = null)))
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = "654321")))
    }

    /** Verifies that changing the PIN refuses a PIN for an account without a tag, a PIN that isn't six digits, a change of a set PIN without its current PIN or with a wrong one, with the attempts left, an invalid refresh token and a disabled account, and masks its values. */
    @Test
    fun changePinFailures() = runServerTest {
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = tagForm(username = "pin_failures_user")
        val session = seedUser(registrationForm = form)
        val pinChange = PinChange(refreshToken = session.bearer.refreshToken, pin = "123456")

        assertEquals(expected = PinChangeOutcome.InvalidPin(failure = PinFailure.NoTag), actual = authenticationUseCases.changePin(pinChange = pinChange))
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = pinChange.copy(pin = null)))
        authenticationUseCases.createTag(userUuid = form.user.uuid).successData()

        listOf("12345", "1234567", "12345a", "").forEach {
            assertEquals(expected = PinChangeOutcome.InvalidPin(failure = PinFailure.Invalid), actual = authenticationUseCases.changePin(pinChange = pinChange.copy(pin = it)))
        }
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = pinChange))
        assertEquals(expected = PinChangeOutcome.InvalidPin(failure = PinFailure.Required), actual = authenticationUseCases.changePin(pinChange = pinChange.copy(pin = "654321")))
        assertEquals(
            expected = PinChangeOutcome.InvalidPin(failure = PinFailure.WrongPin(remainingAttempts = ServerConfigs.value.maxPinAttempts - 1)),
            actual = authenticationUseCases.changePin(pinChange = pinChange.copy(currentPin = "000000", pin = "654321"))
        )
        assertEquals(expected = PinChangeOutcome.Rejected, actual = authenticationUseCases.changePin(pinChange = pinChange.copy(refreshToken = "invalid_refresh_token")))
        assertFalse(actual = pinChange.copy(currentPin = "000000").toString().let { it.contains(other = "000000") || it.contains(other = "123456") || it.contains(other = session.bearer.refreshToken) })

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(deletedAt = now(), modifiedAt = now())))
        assertEquals(expected = PinChangeOutcome.Rejected, actual = authenticationUseCases.changePin(pinChange = pinChange))
    }

    /** Verifies that the tag login of a disabled account, or of an account whose password was reset, is refused, and that the reset removes the tag and the PIN. */
    @Test
    fun loginWithTagRefusals() = runServerTest {
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = tagForm(username = "tag_refusals_user")
        val session = seedUser(registrationForm = form)
        val secret = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        authenticationUseCases.changePin(pinChange = PinChange(refreshToken = session.bearer.refreshToken, pin = "123456"))

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(deletedAt = now(), modifiedAt = now())))
        assertEquals(expected = TagLoginOutcome.Disabled, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret, pin = "123456")))
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(modifiedAt = now())))

        assertIs<PasswordResetOutcome.Success>(value = authenticationUseCases.resetPassword(userUuid = form.user.uuid))
        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret, pin = "123456")))
        val account = useCases.accountUseCases.getAccount(userUuid = form.user.uuid).successData()
        assertEquals(expected = null, actual = account.tagCreatedAt)
        assertEquals(expected = null, actual = account.pinSetAt)

        val newSecret = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        assertEquals(expected = TagLoginOutcome.PasswordChangeRequired, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = form.user.uuid, secret = newSecret)))
    }

    /** Verifies that an account logs in with its password and a tag by default, that an account that can't log in with a tag gets no tag, that taking the tag out of its login methods removes its tag and PIN, and that an account needs at least one login method. */
    @Test
    fun loginMethodsDecideTheTag() = runServerTest {
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = FakeData.registrationForm(username = "password_only_user", permissions = emptyMap())
        val session = seedUser(registrationForm = form)
        assertEquals(expected = setOf(LoginMethod.PASSWORD, LoginMethod.TAG), actual = session.account.loginMethods)
        val passwordOnly = form.account.copy(loginMethods = setOf(LoginMethod.PASSWORD))
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = passwordOnly.copy(modifiedAt = now())))
        assertEquals(expected = Outcome.Conflict, actual = authenticationUseCases.createTag(userUuid = form.user.uuid))

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(modifiedAt = now())))
        val secret = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = PinChange(refreshToken = session.bearer.refreshToken, pin = "123456")))

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = passwordOnly.copy(modifiedAt = now())))
        val account = useCases.accountUseCases.getAccount(userUuid = form.user.uuid).successData()
        assertEquals(expected = null, actual = account.tagCreatedAt)
        assertEquals(expected = null, actual = account.pinSetAt)
        assertEquals(expected = TagLoginOutcome.Rejected, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret, pin = "123456")))

        assertEquals(expected = Outcome.Invalid, actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(loginMethods = emptySet(), modifiedAt = now())))
        val empty = FakeData.registrationForm(username = "no_method_user", permissions = emptyMap()).let { it.copy(account = it.account.copy(loginMethods = emptySet())) }
        assertEquals(expected = RegisterOutcome.Invalid, actual = authenticationUseCases.register(registrationForm = empty))
    }

    /** Verifies that an account that can only log in with a tag is refused the password login and the password reset, sets its first PIN without proof, and then changes it with its current PIN, whose wrong tries count and lock like in a tag login. */
    @Test
    fun tagOnlyAccount() = runServerTest {
        ServerConfigs.set { it.copy(maxPinAttempts = 3) }
        val useCases = dependency.get().useCases
        val authenticationUseCases = useCases.authenticationUseCases
        val form = tagForm(username = "tag_only_user")
        val session = seedUser(registrationForm = form)
        val secret = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.accountUseCases.upsertAccount(account = form.account.copy(loginMethods = setOf(LoginMethod.TAG), modifiedAt = now())))

        assertEquals(expected = LoginOutcome.NotAllowed, actual = authenticationUseCases.login(credentials = form.credentials))
        assertEquals(expected = LoginOutcome.Rejected, actual = authenticationUseCases.login(credentials = UserCredentials(username = form.credentials.username, password = "wrong_password")))
        assertEquals(expected = PasswordResetOutcome.NotAllowed, actual = authenticationUseCases.resetPassword(userUuid = form.user.uuid))
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret)))

        val pinChange = PinChange(refreshToken = session.bearer.refreshToken, pin = "123456")
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = pinChange))
        assertEquals(expected = PinChangeOutcome.InvalidPin(failure = PinFailure.Required), actual = authenticationUseCases.changePin(pinChange = pinChange.copy(pin = "654321")))
        assertEquals(expected = PinChangeOutcome.InvalidPin(failure = PinFailure.WrongPin(remainingAttempts = 2)), actual = authenticationUseCases.changePin(pinChange = pinChange.copy(currentPin = "000000", pin = "654321")))
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = pinChange.copy(currentPin = "123456", pin = "654321")))
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret, pin = "654321")))

        repeat(times = 2) {
            assertIs<PinChangeOutcome.InvalidPin>(value = authenticationUseCases.changePin(pinChange = pinChange.copy(currentPin = "000000")))
        }
        assertEquals(expected = PinChangeOutcome.Locked, actual = authenticationUseCases.changePin(pinChange = pinChange.copy(currentPin = "000000")))
        assertEquals(expected = PinChangeOutcome.Locked, actual = authenticationUseCases.changePin(pinChange = pinChange.copy(currentPin = "654321")))
        assertEquals(expected = TagLoginOutcome.Locked, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret, pin = "654321")))
        assertFalse(actual = pinChange.copy(currentPin = "654321").toString().let { it.contains(other = "654321") || it.contains(other = "123456") })
    }

    /** Verifies that resetting the PIN of an account with a tag sets a temporary PIN of six digits, masked when printed, which logs in and unlocks the tag login, and that an account without a tag or a user without an account gets none. */
    @Test
    fun resetPin() = runServerTest {
        ServerConfigs.set { it.copy(maxPinAttempts = 1) }
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        val form = tagForm(username = "pin_reset_user")
        val session = seedUser(registrationForm = form)

        assertEquals(expected = PinResetOutcome.NotFound, actual = authenticationUseCases.resetPin(userUuid = uuid()))
        assertEquals(expected = PinResetOutcome.NoTag, actual = authenticationUseCases.resetPin(userUuid = form.user.uuid))

        val secret = authenticationUseCases.createTag(userUuid = form.user.uuid).successData()
        assertEquals(expected = PinChangeOutcome.Success(userUuid = form.user.uuid), actual = authenticationUseCases.changePin(pinChange = PinChange(refreshToken = session.bearer.refreshToken, pin = "123456")))
        val tagLogin = TagLogin(userUuid = form.user.uuid, secret = secret)
        assertEquals(expected = TagLoginOutcome.Locked, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = "000000")))

        val reset = assertIs<PinResetOutcome.Success>(value = authenticationUseCases.resetPin(userUuid = form.user.uuid))
        assertEquals(expected = form.user.uuid, actual = reset.userUuid)
        assertTrue(actual = reset.temporaryPin.length == TagLogin.PIN_LENGTH && reset.temporaryPin.all { it in '0'..'9' })
        assertFalse(actual = reset.toString().contains(other = reset.temporaryPin))
        assertIs<TagLoginOutcome.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = reset.temporaryPin)))
    }
}
