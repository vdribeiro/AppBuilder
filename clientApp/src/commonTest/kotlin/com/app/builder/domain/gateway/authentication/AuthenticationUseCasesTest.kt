package com.app.builder.domain.gateway.authentication

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.security.decrypt
import com.app.builder.core.security.deriveKey
import com.app.builder.core.security.encrypt
import com.app.builder.core.security.uuid
import com.app.builder.data.database.SessionSchema
import com.app.builder.data.http.ENDED_SESSION_CURRENT_PIN
import com.app.builder.data.http.LOCKED_CURRENT_PIN
import com.app.builder.data.http.LOCKED_TAG_SECRET
import com.app.builder.data.http.PIN_TAG_SECRET
import com.app.builder.data.http.REFUSED_PIN
import com.app.builder.data.http.RequiredUpdate
import com.app.builder.data.http.ServerProbe
import com.app.builder.data.http.TAG_ONLY_USERNAME
import com.app.builder.data.http.TAG_PIN
import com.app.builder.data.http.TAG_SECRET
import com.app.builder.data.http.TEMPORARY_PASSWORD
import com.app.builder.data.http.TIER_CURRENT_PIN
import com.app.builder.data.http.WRONG_CURRENT_PIN
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.authentication.PinFailure
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.gateway.registeredcode.toRegisteredCodeSchema
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobSchedulerStore
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class AuthenticationUseCasesTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** Verifies that logging in persists the user, account and session and sets them as the current observed user and account. */
    @Test
    fun loginAndObserveCurrentUser() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val userDao = dependency.get()
            .database
            .userQueries
        val sessionDao = dependency.get()
            .database
            .sessionQueries

        val username = FakeData.adminCredentials.username

        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())
        assertNull(actual = userDao.getUserByUsername(username = username).awaitAsOneOrNull())
        assertNull(actual = sessionDao.getSession(userUuid = FakeData.adminUser.uuid).awaitAsOneOrNull())

        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.login(credentials = FakeData.adminCredentials))
        assertEquals(expected = FakeData.adminUser, actual = userDao.getUserByUsername(username = username).awaitAsOneOrNull()?.toUser())
        assertEquals(expected = FakeData.adminUser.uuid, actual = sessionDao.getSession(userUuid = FakeData.adminUser.uuid).awaitAsOneOrNull()?.userUuid)

        assertEquals(expected = FakeData.adminUser.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
        assertEquals(expected = FakeData.adminAccount, actual = authenticationUseCases.observeCurrentAccount().firstOrNull())
    }

    /** Verifies that logging in offline against a pre-existing local session still resolves and observes the current user. */
    @Test
    fun loginOfflineAndObserveCurrentUser() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val userDao = dependency.get()
            .database
            .userQueries
        val sessionDao = dependency.get()
            .database
            .sessionQueries

        val username = FakeData.adminCredentials.username

        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())
        assertNull(actual = userDao.getUserByUsername(username = username).awaitAsOneOrNull())
        assertNull(actual = sessionDao.getSession(userUuid = FakeData.adminUser.uuid).awaitAsOneOrNull())

        val salt = uuid().toString()
        userDao.upsertUser(User = FakeData.adminUser.toUserSchema())
        dependency.get().database.accountQueries.upsertAccount(Account = FakeData.adminAccount.toAccountSchema())
        val encryptedBearer = assertNotNull(actual = FakeData.adminBearerToken.encrypt())
        sessionDao.upsertSession(
            SessionSchema(
                userUuid = FakeData.adminUser.uuid,
                username = username,
                salt = salt,
                verifier = encrypt(content = deriveKey(password = FakeData.adminCredentials.password, salt = salt)!!)!!,
                accessToken = encryptedBearer.accessToken,
                refreshToken = encryptedBearer.refreshToken,
                expiredAt = null,
                tagVerifier = null,
                tagPinVerifier = null,
                tagAttempts = 0
            )
        )

        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.login(credentials = FakeData.adminCredentials))
        assertEquals(expected = FakeData.adminUser, actual = userDao.getUserByUsername(username = username).awaitAsOneOrNull()?.toUser())
        assertEquals(expected = FakeData.adminUser.uuid, actual = sessionDao.getSession(userUuid = FakeData.adminUser.uuid).awaitAsOneOrNull()?.userUuid)

        assertEquals(expected = FakeData.adminUser.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
        assertEquals(expected = FakeData.adminAccount, actual = authenticationUseCases.observeCurrentAccount().firstOrNull())
        assertTrue(actual = queuedJobs().isEmpty())
    }

    /** Verifies that an offline login queues no job, whether it matches or not, and that a match cancels the user's pending logout and keeps its session. */
    @Test
    fun loginOfflineCancelsPendingLogout() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val sessionDao = dependency.get()
            .database
            .sessionQueries

        assertIs<LoginResult.Success>(value = authenticationUseCases.login(credentials = FakeData.adminCredentials))
        val session = awaitVerifier(userUuid = FakeData.adminUser.uuid)

        ClientFlags.set { it.copy(http = false) }
        authenticationUseCases.logout(userUuid = FakeData.adminUser.uuid)
        val logout = queuedJobs().single()
        assertEquals(expected = Job.Type.DELETE, actual = logout.type)
        assertEquals(expected = Job.State.PENDING, actual = logout.state)

        assertEquals(expected = LoginResult.NoConnection, actual = authenticationUseCases.login(credentials = UserCredentials(username = FakeData.adminCredentials.username, password = "wrong_password")))
        assertEquals(expected = LoginResult.NoConnection, actual = authenticationUseCases.login(credentials = FakeData.credentials))
        assertEquals(expected = listOf(logout), actual = queuedJobs())

        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.login(credentials = FakeData.adminCredentials))
        assertEquals(expected = listOf(logout.copy(state = Job.State.CANCELED)), actual = queuedJobs())
        assertEquals(expected = session, actual = sessionDao.getSession(userUuid = FakeData.adminUser.uuid).awaitAsOneOrNull())
        assertEquals(expected = FakeData.adminUser.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
    }

    /** Verifies that each answer the server refuses a login with maps to its own result, and that none of them logs a user in. */
    @Test
    fun loginFailures() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases

        assertEquals(expected = LoginResult.WrongCredentials, actual = authenticationUseCases.login(credentials = UserCredentials(username = FakeData.adminCredentials.username, password = "wrong_password")))
        assertEquals(expected = LoginResult.AccountDisabled, actual = authenticationUseCases.login(credentials = UserCredentials(username = "disabled_user", password = "password")))
        assertEquals(expected = LoginResult.TooManyAttempts, actual = authenticationUseCases.login(credentials = UserCredentials(username = "rate_limited_user", password = "password")))
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())
    }

    /** Verifies that a login with a temporary password asks for its replacement and logs no user in. */
    @Test
    fun loginWithTemporaryPassword() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases

        assertEquals(expected = LoginResult.PasswordChangeRequired, actual = authenticationUseCases.login(credentials = UserCredentials(username = FakeData.credentials.username, password = TEMPORARY_PASSWORD)))
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())
    }

    /** Verifies that replacing a temporary password logs in with the new one, and that a wrong temporary password, a refused new password and no connection log no user in. */
    @Test
    fun changeTemporaryPassword() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val temporary = UserCredentials(username = FakeData.credentials.username, password = TEMPORARY_PASSWORD)

        assertEquals(expected = LoginResult.WrongCredentials, actual = authenticationUseCases.changeTemporaryPassword(credentials = FakeData.credentials, newPassword = "a_new_password"))
        assertEquals(expected = LoginResult.PasswordRefused(failure = PasswordFailure.TooShort(minLength = 10)), actual = authenticationUseCases.changeTemporaryPassword(credentials = temporary, newPassword = "short"))
        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = LoginResult.NoConnection, actual = authenticationUseCases.changeTemporaryPassword(credentials = temporary, newPassword = FakeData.credentials.password))
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())

        ClientFlags.set { it.copy(http = true) }
        assertEquals(expected = LoginResult.Success(user = FakeData.user), actual = authenticationUseCases.changeTemporaryPassword(credentials = temporary, newPassword = FakeData.credentials.password))
        assertEquals(expected = FakeData.user.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
    }

    /** Verifies that a login the server answers and refuses is not tried offline, even when the password matches the stored verifier, while the same login succeeds offline once the server can't be reached. */
    @Test
    fun loginRefusedByTheServerIsNotTriedOffline() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val credentials = UserCredentials(username = FakeData.adminCredentials.username, password = "old_password")

        val salt = uuid().toString()
        dependency.get().database.userQueries.upsertUser(User = FakeData.adminUser.toUserSchema())
        dependency.get().database.accountQueries.upsertAccount(Account = FakeData.adminAccount.toAccountSchema())
        val encryptedBearer = assertNotNull(actual = FakeData.adminBearerToken.encrypt())
        dependency.get().database.sessionQueries.upsertSession(
            SessionSchema(
                userUuid = FakeData.adminUser.uuid,
                username = credentials.username,
                salt = salt,
                verifier = encrypt(content = deriveKey(password = credentials.password, salt = salt)!!)!!,
                accessToken = encryptedBearer.accessToken,
                refreshToken = encryptedBearer.refreshToken,
                expiredAt = null,
                tagVerifier = null,
                tagPinVerifier = null,
                tagAttempts = 0
            )
        )

        assertEquals(expected = LoginResult.WrongCredentials, actual = authenticationUseCases.login(credentials = credentials))
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.login(credentials = credentials))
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

    /** Verifies that an online login stores the session's verifier, encrypted, in the background, after which the same credentials log in offline. */
    @Test
    fun loginStoresVerifierInBackground() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases

        assertIs<LoginResult.Success>(value = authenticationUseCases.login(credentials = FakeData.adminCredentials))
        val session = awaitVerifier(userUuid = FakeData.adminUser.uuid)
        assertEquals(expected = deriveKey(password = FakeData.adminCredentials.password, salt = session.salt), actual = decrypt(content = session.verifier!!))

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.login(credentials = FakeData.adminCredentials))
    }

    /** Verifies that a login refused for the app version is not tried offline, even when the password matches the stored verifier. */
    @Test
    fun loginRefusedForTheAppVersionIsNotTriedOffline() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases

        assertIs<LoginResult.Success>(value = authenticationUseCases.login(credentials = FakeData.adminCredentials))
        awaitVerifier(userUuid = FakeData.adminUser.uuid)

        RequiredUpdate.set { RequiredUpdate(link = null) }
        assertEquals(expected = LoginResult.Failed, actual = authenticationUseCases.login(credentials = FakeData.adminCredentials))
    }

    /** Verifies that a session without a verifier refuses an offline login, even with the right password. */
    @Test
    fun loginOfflineWithoutVerifier() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val encryptedBearer = assertNotNull(actual = FakeData.adminBearerToken.encrypt())
        dependency.get().database.userQueries.upsertUser(User = FakeData.adminUser.toUserSchema())
        dependency.get().database.sessionQueries.upsertSession(
            SessionSchema(
                userUuid = FakeData.adminUser.uuid,
                username = FakeData.adminCredentials.username,
                salt = uuid().toString(),
                verifier = null,
                accessToken = encryptedBearer.accessToken,
                refreshToken = encryptedBearer.refreshToken,
                expiredAt = null,
                tagVerifier = null,
                tagPinVerifier = null,
                tagAttempts = 0
            )
        )

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = LoginResult.NoConnection, actual = authenticationUseCases.login(credentials = FakeData.adminCredentials))
    }

    /** Verifies that a verifier is stored only in a session that still has the salt it was derived for and no verifier yet. */
    @Test
    fun verifierIsStoredOnlyForItsSalt() = runUnitTest {
        val sessionDao = dependency.get()
            .database
            .sessionQueries
        val encryptedBearer = assertNotNull(actual = FakeData.adminBearerToken.encrypt())
        val userUuid = FakeData.adminUser.uuid
        sessionDao.upsertSession(
            SessionSchema(
                userUuid = userUuid,
                username = FakeData.adminCredentials.username,
                salt = "current_salt",
                verifier = null,
                accessToken = encryptedBearer.accessToken,
                refreshToken = encryptedBearer.refreshToken,
                expiredAt = null,
                tagVerifier = null,
                tagPinVerifier = null,
                tagAttempts = 0
            )
        )

        assertEquals(expected = 0L, actual = sessionDao.setSessionVerifier(verifier = "stale", userUuid = userUuid, salt = "previous_salt"))
        assertEquals(expected = 1L, actual = sessionDao.setSessionVerifier(verifier = "current", userUuid = userUuid, salt = "current_salt"))
        assertEquals(expected = 0L, actual = sessionDao.setSessionVerifier(verifier = "late", userUuid = userUuid, salt = "current_salt"))
        assertEquals(expected = "current", actual = sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()?.verifier)

        sessionDao.resetSessionVerifier(salt = "new_salt", userUuid = userUuid)
        val reset = assertNotNull(actual = sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull())
        assertEquals(expected = "new_salt", actual = reset.salt)
        assertNull(actual = reset.verifier)
    }

    /** Verifies that changing the password with the current one replaces the session's salt and verifier with ones derived from the new password, keeping its tokens. */
    @Test
    fun changePassword() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val sessionDao = dependency.get()
            .database
            .sessionQueries
        val userUuid = FakeData.adminUser.uuid

        assertEquals(expected = PasswordResult.Failed, actual = authenticationUseCases.changePassword(userUuid = userUuid, currentPassword = FakeData.adminCredentials.password, newPassword = "new_password"))

        assertIs<LoginResult.Success>(value = authenticationUseCases.login(credentials = FakeData.adminCredentials))
        val session = awaitVerifier(userUuid = userUuid)

        assertEquals(expected = PasswordResult.Success(data = Unit), actual = authenticationUseCases.changePassword(userUuid = userUuid, currentPassword = FakeData.adminCredentials.password, newPassword = "new_password"))

        val updatedSession = awaitVerifier(userUuid = userUuid)
        assertNotEquals(illegal = session.salt, actual = updatedSession.salt)
        assertEquals(expected = deriveKey(password = "new_password", salt = updatedSession.salt), actual = decrypt(content = updatedSession.verifier!!))
        assertEquals(expected = session.copy(salt = updatedSession.salt, verifier = updatedSession.verifier), actual = updatedSession)
    }

    /** Verifies that a password change the server refuses or that has no connection reports why and leaves the session's salt and verifier unchanged, and that one answered by ending the session marks it expired. */
    @Test
    fun changePasswordFailures() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val sessionDao = dependency.get()
            .database
            .sessionQueries
        val userUuid = FakeData.adminUser.uuid

        assertIs<LoginResult.Success>(value = authenticationUseCases.login(credentials = FakeData.adminCredentials))
        val session = assertNotNull(actual = sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull())

        assertEquals(
            expected = PasswordResult.Refused(failure = PasswordFailure.WrongPassword(remainingAttempts = 2)),
            actual = authenticationUseCases.changePassword(userUuid = userUuid, currentPassword = "wrong_password", newPassword = "new_password")
        )
        assertEquals(
            expected = PasswordResult.Refused(failure = PasswordFailure.TooShort(minLength = 10)),
            actual = authenticationUseCases.changePassword(userUuid = userUuid, currentPassword = FakeData.adminCredentials.password, newPassword = "short")
        )

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = PasswordResult.Failed, actual = authenticationUseCases.changePassword(userUuid = userUuid, currentPassword = FakeData.adminCredentials.password, newPassword = "new_password"))

        assertEquals(expected = session, actual = sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull())

        ClientFlags.set { it.copy(http = true) }
        assertEquals(expected = PasswordResult.SessionEnded, actual = authenticationUseCases.changePassword(userUuid = userUuid, currentPassword = "last_wrong_password", newPassword = "new_password"))
        assertNotNull(actual = sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()?.expiredAt)
    }

    /** Verifies that logging out clears the current observed user and account after a successful login. */
    @Test
    fun logout() = runUnitTest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases

        assertIs<LoginResult.Success>(value = authenticationUseCases.login(credentials = FakeData.adminCredentials))

        assertEquals(expected = FakeData.adminUser.uuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)

        authenticationUseCases.logout(userUuid = FakeData.adminUser.uuid)
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())
        assertNull(actual = authenticationUseCases.observeCurrentAccount().firstOrNull())
    }

    /** Verifies that a server that answers is available, and unavailable while the http client flag is disabled. */
    @Test
    fun probeServer() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases

        ClientFlags.set { it.copy(http = true) }
        assertEquals(expected = ServerProbe.AVAILABLE, actual = authenticationUseCases.probeServer(address = "https://other.example.com"))

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = ServerProbe.UNAVAILABLE, actual = authenticationUseCases.probeServer(address = "https://other.example.com"))
    }

    /** Verifies that the pending, running and failed changes of every user are counted, leaving out the finished ones and the downloads. */
    @Test
    fun getUnsentChangesCount() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val jobStore = JobSchedulerStore(database = dependency.get().database)
        assertEquals(expected = 0L, actual = authenticationUseCases.getUnsentChangesCount())

        listOf(
            Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK, type = Job.Type.POST),
            Job(userUuid = FakeData.user.uuid, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.FAILED),
            Job(userUuid = FakeData.user.uuid, entityType = EntityType.TASK, type = Job.Type.DELETE, state = Job.State.RUNNING),
            Job(userUuid = FakeData.user.uuid, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.COMPLETE),
            Job(userUuid = FakeData.user.uuid, entityType = EntityType.TASK, type = Job.Type.POST, state = Job.State.CANCELED),
            Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK, type = Job.Type.GET)
        ).forEach { jobStore.upsertJob(job = it) }

        assertEquals(expected = 3L, actual = authenticationUseCases.getUnsentChangesCount())
    }

    /**
     * Waits, in real time, until the session of [userUuid] has a verifier.
     *
     * @param userUuid The unique identifier of the user whose session to wait for.
     * @return The session, with its verifier.
     */
    private suspend fun awaitVerifier(userUuid: Uuid): SessionSchema = withContext(context = Dispatchers.Default) {
        withTimeout(timeout = 10.seconds) {
            val sessionDao = dependency.get().database.sessionQueries
            var session = sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()
            while (session?.verifier == null) {
                delay(timeMillis = 10)
                session = sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()
            }
            session
        }
    }

    /** Verifies that a tag logs in, that a tag whose login needs a PIN is refused without it or with a wrong one, and that a tag the server refuses, a locked tag, and a tag without a stored session while the server can't be reached each tell why. */
    @Test
    fun loginWithTag() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val userUuid = FakeData.adminUser.uuid

        assertEquals(expected = LoginResult.WrongCredentials, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = "unknown_secret")))
        assertEquals(expected = LoginResult.WrongCredentials, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = uuid(), secret = TAG_SECRET)))
        assertEquals(expected = LoginResult.TooManyAttempts, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = LOCKED_TAG_SECRET)))
        assertEquals(expected = LoginResult.PinRefused(failure = PinFailure.Required), actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = PIN_TAG_SECRET)))
        assertEquals(
            expected = LoginResult.PinRefused(failure = PinFailure.WrongPin(remainingAttempts = 2)),
            actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = PIN_TAG_SECRET, pin = "000000"))
        )
        assertNull(actual = authenticationUseCases.observeCurrentUser().firstOrNull())

        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = TAG_SECRET)))
        assertEquals(expected = userUuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = LoginResult.NoConnection, actual = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = FakeData.user.uuid, secret = TAG_SECRET)))
    }

    /** Verifies that an online login with a tag stores its verifiers, encrypted, in the background, after which the same tag logs in offline, canceling the pending logout, while another secret doesn't. */
    @Test
    fun loginWithTagOffline() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val tagLogin = TagLogin(userUuid = FakeData.adminUser.uuid, secret = TAG_SECRET)

        assertIs<LoginResult.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        val session = awaitSession(userUuid = tagLogin.userUuid) { it.tagVerifier != null }
        allowTag()
        assertEquals(expected = deriveKey(password = TAG_SECRET, salt = session.salt), actual = decrypt(content = session.tagVerifier!!))
        assertNull(actual = session.tagPinVerifier)

        ClientFlags.set { it.copy(http = false) }
        authenticationUseCases.logout(userUuid = tagLogin.userUuid)
        assertEquals(expected = LoginResult.NoConnection, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(secret = "another_secret")))
        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        assertEquals(expected = tagLogin.userUuid, actual = authenticationUseCases.observeCurrentUser().firstOrNull()?.uuid)
        assertEquals(expected = Job.State.CANCELED, actual = queuedJobs().single().state)
    }

    /** Verifies that a tag login refused for the app version is not tried offline, even when the tag matches the stored verifier. */
    @Test
    fun loginWithTagRefusedForTheAppVersionIsNotTriedOffline() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val tagLogin = TagLogin(userUuid = FakeData.adminUser.uuid, secret = TAG_SECRET)

        assertIs<LoginResult.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        awaitSession(userUuid = tagLogin.userUuid) { it.tagVerifier != null }
        allowTag()

        RequiredUpdate.set { RequiredUpdate(link = null) }
        assertEquals(expected = LoginResult.Failed, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
    }

    /** Verifies that, while registered codes are on, an offline tag login of an account with a registered tag stored on this device is refused from another tag and logs in from the registered one, also away from the place of the tag. */
    @Test
    fun loginWithRegisteredTagOffline() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val tagLogin = TagLogin(userUuid = FakeData.adminUser.uuid, secret = TAG_SECRET)
        assertIs<LoginResult.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        awaitSession(userUuid = tagLogin.userUuid) { it.tagVerifier != null }
        allowTag()
        val registeredCode = RegisteredCode(identifier = "04LOGIN", instruction = RegisteredCode.Instruction.OPEN, entityType = EntityType.ACCOUNT, entityUuid = tagLogin.userUuid)
        dependency.get().database.registeredCodeQueries.upsertRegisteredCode(RegisteredCode = registeredCode.toRegisteredCodeSchema())

        ClientFlags.set { it.copy(http = false, registeredCodes = true) }
        authenticationUseCases.logout(userUuid = tagLogin.userUuid)
        assertEquals(expected = LoginResult.WrongCredentials, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        assertEquals(expected = LoginResult.WrongCredentials, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04COPY")))
        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04LOGIN")))

        dependency.get().database.registeredCodeQueries.upsertRegisteredCode(RegisteredCode = registeredCode.copy(latitude = 38.7223, longitude = -9.1393).toRegisteredCodeSchema())
        assertEquals(expected = LoginResult.WrongCredentials, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04COPY", latitude = 38.7223, longitude = -9.1393)))
        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(identifier = "04LOGIN")))
    }

    /** Verifies that a tag logged in online with its PIN asks for it offline, counts wrong PINs, clearing the count on the right one, and that the device forgets the tag on the last wrong PIN. */
    @Test
    fun loginWithTagAndPinOffline() = runUnitTest {
        ServerConfigs.set { it.copy(maxPinAttempts = 3) }
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val tagLogin = TagLogin(userUuid = FakeData.adminUser.uuid, secret = PIN_TAG_SECRET, pin = TAG_PIN)
        val wrongPin = tagLogin.copy(pin = "000000")

        assertIs<LoginResult.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        awaitSession(userUuid = tagLogin.userUuid) { it.tagPinVerifier != null }
        allowTag()

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = LoginResult.PinRefused(failure = PinFailure.Required), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin.copy(pin = null)))
        assertEquals(expected = LoginResult.PinRefused(failure = PinFailure.WrongPin(remainingAttempts = 2)), actual = authenticationUseCases.loginWithTag(tagLogin = wrongPin))
        assertEquals(expected = LoginResult.PinRefused(failure = PinFailure.WrongPin(remainingAttempts = 1)), actual = authenticationUseCases.loginWithTag(tagLogin = wrongPin))
        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))

        assertEquals(expected = LoginResult.PinRefused(failure = PinFailure.WrongPin(remainingAttempts = 2)), actual = authenticationUseCases.loginWithTag(tagLogin = wrongPin))
        assertEquals(expected = LoginResult.PinRefused(failure = PinFailure.WrongPin(remainingAttempts = 1)), actual = authenticationUseCases.loginWithTag(tagLogin = wrongPin))
        assertEquals(expected = LoginResult.TooManyAttempts, actual = authenticationUseCases.loginWithTag(tagLogin = wrongPin))
        assertEquals(expected = LoginResult.NoConnection, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        val session = dependency.get().database.sessionQueries.getSession(userUuid = tagLogin.userUuid).awaitAsOneOrNull()
        assertNull(actual = session?.tagVerifier)
        assertNull(actual = session?.tagPinVerifier)
    }

    /** Verifies that changing the PIN deletes the tag verifiers stored on the device and requests a sync of the account, and that a wrong or locked current PIN, a refused PIN, a refused removal, an ended session and a change without a connection or a session each tell why. */
    @Test
    fun changePin() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        val userUuid = FakeData.adminUser.uuid
        assertEquals(expected = PinResult.Failed, actual = authenticationUseCases.changePin(userUuid = userUuid, currentPin = null, pin = TAG_PIN))

        assertIs<LoginResult.Success>(value = authenticationUseCases.loginWithTag(tagLogin = TagLogin(userUuid = userUuid, secret = TAG_SECRET)))
        awaitSession(userUuid = userUuid) { it.tagVerifier != null }

        assertEquals(expected = PinResult.PinRefused(failure = PinFailure.WrongPin(remainingAttempts = 2)), actual = authenticationUseCases.changePin(userUuid = userUuid, currentPin = WRONG_CURRENT_PIN, pin = TAG_PIN))
        assertEquals(expected = PinResult.Locked, actual = authenticationUseCases.changePin(userUuid = userUuid, currentPin = LOCKED_CURRENT_PIN, pin = TAG_PIN))
        assertEquals(expected = PinResult.PinRefused(failure = PinFailure.Invalid), actual = authenticationUseCases.changePin(userUuid = userUuid, currentPin = null, pin = REFUSED_PIN))
        assertEquals(expected = PinResult.PinRefused(failure = PinFailure.RequiredByTier), actual = authenticationUseCases.changePin(userUuid = userUuid, currentPin = TIER_CURRENT_PIN, pin = null))
        assertNotNull(actual = awaitSession(userUuid = userUuid) { true }.tagVerifier)

        assertEquals(expected = PinResult.Success, actual = authenticationUseCases.changePin(userUuid = userUuid, currentPin = null, pin = TAG_PIN))
        assertNull(actual = awaitSession(userUuid = userUuid) { true }.tagVerifier)
        assertTrue(actual = queuedJobs().any { it.type == Job.Type.GET && it.entityUuid == userUuid })
        assertEquals(expected = PinResult.Success, actual = authenticationUseCases.changePin(userUuid = userUuid, currentPin = TAG_PIN, pin = null))

        assertEquals(expected = PinResult.SessionEnded, actual = authenticationUseCases.changePin(userUuid = userUuid, currentPin = ENDED_SESSION_CURRENT_PIN, pin = TAG_PIN))
        assertTrue(actual = authenticationUseCases.observeSessionExpired().first())

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = PinResult.Failed, actual = authenticationUseCases.changePin(userUuid = userUuid, currentPin = null, pin = TAG_PIN))
    }

    /** Verifies that a password login the server refuses as not allowed says so, and that a tag is only logged in offline while the stored account can log in with a tag. */
    @Test
    fun loginMethodsAreFollowed() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        assertEquals(expected = LoginResult.MethodNotAllowed, actual = authenticationUseCases.login(credentials = UserCredentials(username = TAG_ONLY_USERNAME, password = "password")))

        val tagLogin = TagLogin(userUuid = FakeData.adminUser.uuid, secret = TAG_SECRET)
        assertIs<LoginResult.Success>(value = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        awaitSession(userUuid = tagLogin.userUuid) { it.tagVerifier != null }

        ClientFlags.set { it.copy(http = false) }
        allowTag(loginMethods = setOf(LoginMethod.PASSWORD))
        assertEquals(expected = LoginResult.NoConnection, actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
        allowTag(loginMethods = setOf(LoginMethod.TAG))
        assertEquals(expected = LoginResult.Success(user = FakeData.adminUser), actual = authenticationUseCases.loginWithTag(tagLogin = tagLogin))
    }

    /** Verifies that a stored account that can't log in with a password isn't logged in offline with the right password. */
    @Test
    fun loginOfflineFollowsTheLoginMethods() = runUnitTest {
        val authenticationUseCases = dependency.get().userGraph.useCases.authenticationUseCases
        assertIs<LoginResult.Success>(value = authenticationUseCases.login(credentials = FakeData.adminCredentials))
        awaitVerifier(userUuid = FakeData.adminUser.uuid)
        allowTag(loginMethods = setOf(LoginMethod.TAG))

        ClientFlags.set { it.copy(http = false) }
        assertEquals(expected = LoginResult.MethodNotAllowed, actual = authenticationUseCases.login(credentials = FakeData.adminCredentials))
    }

    /**
     * Stores the account of the admin on the device with [loginMethods].
     *
     * @param loginMethods The ways the stored account can log in.
     */
    private suspend fun allowTag(loginMethods: Set<LoginMethod> = setOf(LoginMethod.PASSWORD, LoginMethod.TAG)) {
        dependency.get().database.accountQueries.upsertAccount(Account = FakeData.adminAccount.copy(loginMethods = loginMethods).toAccountSchema())
    }

    /**
     * Waits, in real time, until the session of [userUuid] matches [predicate].
     *
     * @param userUuid The unique identifier of the user whose session to wait for.
     * @param predicate What the session is waited to match.
     * @return The matching session.
     */
    private suspend fun awaitSession(userUuid: Uuid, predicate: (SessionSchema) -> Boolean): SessionSchema = withContext(context = Dispatchers.Default) {
        withTimeout(timeout = 10.seconds) {
            val sessionDao = dependency.get().database.sessionQueries
            var session = sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()
            while (session == null || !predicate(session)) {
                delay(timeMillis = 10)
                session = sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()
            }
            session
        }
    }
}
