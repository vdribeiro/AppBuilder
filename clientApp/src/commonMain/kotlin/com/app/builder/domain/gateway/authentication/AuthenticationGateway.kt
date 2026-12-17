package com.app.builder.domain.gateway.authentication

import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import io.ktor.http.HttpStatusCode
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.contentEqualsInConstantTime
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.core.security.decrypt
import com.app.builder.core.security.deriveKey
import com.app.builder.core.security.encrypt
import com.app.builder.core.security.toUuid
import com.app.builder.core.security.uuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.URL
import com.app.builder.data.http.plugin.UnauthorizedException
import com.app.builder.data.http.plugin.UnsuccessfulStatusException
import com.app.builder.data.http.post
import com.app.builder.data.serializer.decode
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.PreferencesFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.authentication.BearerToken
import com.app.builder.domain.authentication.PasswordChange
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.authentication.PinChange
import com.app.builder.domain.authentication.PinFailure
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.TemporaryPasswordChange
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.gateway.registeredcode.RegisteredCodeRepository
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registeredcode.RegisteredCodeCheck
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.queueGet
import com.app.builder.domain.scheduler.toHeaderMap
import com.app.builder.domain.user.User
import database.AppDatabase

/**
 * Gateway implementation for Authentication Use Cases and Repository.
 *
 * @property database The SQLite database instance for user and session data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 * @property registeredCodeRepository The repository checking the tag of an offline tag login against the registered codes stored on this device.
 */
class AuthenticationGateway(
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler,
    private val registeredCodeRepository: RegisteredCodeRepository
): AuthenticationUseCases, AuthenticationRepository {

    /** Query interface for the users table. */
    private val userDao = database.userQueries
    /** Query interface for the sessions table. */
    private val sessionDao = database.sessionQueries
    /** Query interface for the accounts table. */
    private val accountDao = database.accountQueries
    /** Scope the session verifiers are derived and checked in, outliving the screen that logged in. */
    private val scope = CoroutineScope(context = SupervisorJob())

    override fun observeCurrentUser(): Flow<User?> =
        observeCurrentUserUuid()
            .flatMapLatest { userUuid ->
                when (userUuid) {
                    null -> flowOf(value = null)
                    else -> userDao.getUser(userUuid = userUuid)
                        .asFlow { it.toUser() }
                        .map { it.firstOrNull() }
                }
            }
            .distinctUntilChanged()
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe current user", throwable = it)
                emit(value = null)
            }

    override fun observeCurrentAccount(): Flow<Account?> =
        observeCurrentUserUuid()
            .flatMapLatest { userUuid ->
                when (userUuid) {
                    null -> flowOf(value = null)
                    else -> accountDao.getAccount(userUuid = userUuid)
                        .asFlow { it.toAccount() }
                        .map { it.firstOrNull() }
                }
            }
            .distinctUntilChanged()
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe current account", throwable = it)
                emit(value = null)
            }

    override fun observeSessionExpired(): Flow<Boolean> =
        observeCurrentUserUuid()
            .flatMapLatest { userUuid ->
                when (userUuid) {
                    null -> flowOf(value = false)
                    else -> sessionDao.getSession(userUuid = userUuid)
                        .asFlow { it.expiredAt != null }
                        .map { it.firstOrNull() ?: false }
                }
            }
            .distinctUntilChanged()
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the session state", throwable = it)
                emit(value = false)
            }

    override suspend fun login(credentials: UserCredentials): LoginResult = withContext(context = Dispatcher.IO) {
        val verifierMatch = matchStoredVerifier(credentials = credentials)
        try {
            val result = when (val result = httpClient.post<UserCredentials, Authentication>(
                request = HttpRequest(url = URL.Login),
                body = credentials
            )) {
                is HttpResult.Error -> {
                    Telemetry.error(tag = TAG, message = "Unable to login", throwable = result.error)
                    // The offline login is only tried when the server gave no answer
                    return@withContext when (val error = result.error) {
                        is UnauthorizedException -> LoginResult.WrongCredentials
                        is UnsuccessfulStatusException if error.status == HttpStatusCode.Forbidden -> LoginResult.AccountDisabled
                        is UnsuccessfulStatusException if error.status == HttpStatusCode.Conflict -> LoginResult.PasswordChangeRequired
                        is UnsuccessfulStatusException if error.status == HttpStatusCode.MethodNotAllowed -> LoginResult.MethodNotAllowed
                        is UnsuccessfulStatusException if error.status == HttpStatusCode.TooManyRequests -> LoginResult.TooManyAttempts
                        is UnsuccessfulStatusException -> LoginResult.Failed
                        else -> {
                            Telemetry.info(tag = TAG, message = "Trying offline login")
                            loginOffline(credentials = credentials, verifierMatch = verifierMatch)
                        }
                    }
                }

                is HttpResult.Success -> result.data
            }

            Telemetry.info(tag = TAG, message = "Successfully logged in")
            val userSession = openSession(result = result) ?: return@withContext LoginResult.Failed
            storeVerifier(credentials = credentials, userUuid = userSession.user.uuid, salt = userSession.salt)
            LoginResult.Success(user = userSession.user)
        } finally {
            verifierMatch.cancel()
        }
    }

    override suspend fun loginWithTag(tagLogin: TagLogin): LoginResult = withContext(context = Dispatcher.IO) {
        val result = when (val result = httpClient.post<TagLogin, Authentication>(
            request = HttpRequest(url = URL.TagLogin),
            body = tagLogin
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to login with tag", throwable = result.error)
                // The offline login is only tried when the server gave no answer
                return@withContext when (val error = result.error) {
                    is UnauthorizedException -> LoginResult.WrongCredentials
                    is UnsuccessfulStatusException if error.status == HttpStatusCode.BadRequest -> decode<PinFailure>(value = error.body)?.let { LoginResult.PinRefused(failure = it) } ?: LoginResult.Failed
                    is UnsuccessfulStatusException if error.status == HttpStatusCode.Forbidden -> LoginResult.AccountDisabled
                    is UnsuccessfulStatusException if error.status == HttpStatusCode.Conflict -> LoginResult.PasswordChangeRequired
                    is UnsuccessfulStatusException if error.status == HttpStatusCode.TooManyRequests -> LoginResult.TooManyAttempts
                    is UnsuccessfulStatusException -> LoginResult.Failed
                    else -> {
                        Telemetry.info(tag = TAG, message = "Trying offline tag login")
                        loginOfflineWithTag(tagLogin = tagLogin)
                    }
                }
            }

            is HttpResult.Success -> result.data
        }

        Telemetry.info(tag = TAG, message = "Successfully logged in with tag")
        val userSession = openSession(result = result) ?: return@withContext LoginResult.Failed
        storeTagVerifiers(tagLogin = tagLogin, salt = userSession.salt)
        LoginResult.Success(user = userSession.user)
    }

    override suspend fun changeTemporaryPassword(credentials: UserCredentials, newPassword: String): LoginResult = withContext(context = Dispatcher.IO) {
        when (val result = httpClient.post<TemporaryPasswordChange, String>(
            request = HttpRequest(url = URL.SetPassword),
            body = TemporaryPasswordChange(
                username = credentials.username,
                temporaryPassword = credentials.password,
                newPassword = newPassword
            )
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to replace the temporary password", throwable = result.error)
                return@withContext when (val error = result.error) {
                    is UnauthorizedException -> LoginResult.WrongCredentials
                    is UnsuccessfulStatusException if error.status == HttpStatusCode.BadRequest -> decode<PasswordFailure>(value = error.body)?.let { LoginResult.PasswordRefused(failure = it) } ?: LoginResult.Failed
                    is UnsuccessfulStatusException if error.status == HttpStatusCode.Forbidden -> LoginResult.AccountDisabled
                    is UnsuccessfulStatusException if error.status == HttpStatusCode.TooManyRequests -> LoginResult.TooManyAttempts
                    is UnsuccessfulStatusException -> LoginResult.Failed
                    else -> LoginResult.NoConnection
                }
            }

            is HttpResult.Success -> Unit
        }
        Telemetry.info(tag = TAG, message = "Successfully replaced the temporary password")
        login(credentials = UserCredentials(username = credentials.username, password = newPassword))
    }

    override suspend fun logout(userUuid: Uuid) = withContext(context = Dispatcher.IO) {
        val job = Job(
            userUuid = userUuid,
            entityType = EntityType.ACCOUNT,
            type = Job.Type.DELETE,
            conflictPolicy = Job.ConflictPolicy.REPLACE,
            payload = swapUser(userUuid = null) ?: return@withContext
        )
        scheduler.queue(job = job)
    }

    override suspend fun changePassword(userUuid: Uuid, currentPassword: String, newPassword: String): PasswordResult<Unit> = withContext(context = Dispatcher.IO) {
        val session = database.safeTransaction {
            sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get session", throwable = it)
            return@withContext PasswordResult.Failed
        } ?: run {
            Telemetry.error(tag = TAG, message = "No session found for user $userUuid")
            return@withContext PasswordResult.Failed
        }
        val refreshToken = session.toBearerToken().decrypt()?.refreshToken ?: run {
            Telemetry.error(tag = TAG, message = "Unable to decrypt tokens")
            return@withContext PasswordResult.Failed
        }

        when (val result = httpClient.post<PasswordChange, String>(
            request = HttpRequest(url = URL.ChangePassword),
            body = PasswordChange(refreshToken = refreshToken, currentPassword = currentPassword, newPassword = newPassword)
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to change password", throwable = result.error)
                val passwordResult = result.error.toPasswordResult()
                if (passwordResult == PasswordResult.SessionEnded) expireSession(userUuid = userUuid)
                return@withContext passwordResult
            }

            is HttpResult.Success -> Unit
        }
        Telemetry.info(tag = TAG, message = "Successfully changed the password of user $userUuid")

        val salt = uuid().toString()
        val reset = database.safeTransaction {
            sessionDao.resetSessionVerifier(salt = salt, userUuid = userUuid) > 0
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to reset session verifier", throwable = it)
        }.getOrDefault(defaultValue = false)
        if (!reset) {
            database.safeTransaction {
                deleteSession(userUuid = userUuid)
            }.onFailure {
                Telemetry.error(tag = TAG, message = "Unable to delete the session of user $userUuid after its verifier could not be reset", throwable = it)
            }
            return@withContext PasswordResult.Success(data = Unit)
        }
        storeVerifier(credentials = UserCredentials(username = session.username, password = newPassword), userUuid = userUuid, salt = salt)
        PasswordResult.Success(data = Unit)
    }

    override suspend fun changePin(userUuid: Uuid, currentPin: String?, pin: String?): PinResult = withContext(context = Dispatcher.IO) {
        val session = database.safeTransaction {
            sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get session", throwable = it)
            return@withContext PinResult.Failed
        } ?: run {
            Telemetry.error(tag = TAG, message = "No session found for user $userUuid")
            return@withContext PinResult.Failed
        }
        val refreshToken = session.toBearerToken().decrypt()?.refreshToken ?: run {
            Telemetry.error(tag = TAG, message = "Unable to decrypt tokens")
            return@withContext PinResult.Failed
        }

        when (val result = httpClient.post<PinChange, String>(
            request = HttpRequest(url = URL.Pin),
            body = PinChange(refreshToken = refreshToken, currentPin = currentPin, pin = pin)
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to change PIN", throwable = result.error)
                return@withContext when (val error = result.error) {
                    is UnauthorizedException -> PinResult.SessionEnded.also { expireSession(userUuid = userUuid) }
                    is UnsuccessfulStatusException if error.status == HttpStatusCode.BadRequest ->
                        decode<PinFailure>(value = error.body)?.let { PinResult.PinRefused(failure = it) } ?: PinResult.Failed

                    is UnsuccessfulStatusException if error.status == HttpStatusCode.TooManyRequests -> PinResult.Locked
                    else -> PinResult.Failed
                }
            }

            is HttpResult.Success -> Unit
        }
        Telemetry.info(tag = TAG, message = "Successfully changed the PIN of user $userUuid")

        database.safeTransaction {
            sessionDao.clearSessionTagVerifiers(userUuid = userUuid)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to delete the tag verifiers of user $userUuid", throwable = it)
        }
        scheduler.queueGet(userUuid = userUuid, entityType = EntityType.ACCOUNT, entityUuid = userUuid)
        PinResult.Success
    }

    override suspend fun executeLogout(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        val userUuid = job.payload?.toUuid() ?: run {
            val throwable = Throwable(message = "Invalid payload")
            Telemetry.error(tag = TAG, message = "Unable to execute logout", throwable = throwable)
            return@withContext throwable.toJobResult()
        }
        val bearerToken = database.safeTransaction {
            getSessionBearerToken(userUuid = userUuid)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get session", throwable = it)
            return@withContext it.toJobResult()
        } ?: run {
            val throwable = Throwable(message = "No token found")
            Telemetry.error(tag = TAG, message = "Unable to execute logout", throwable = throwable)
            return@withContext throwable.toJobResult()
        }
        val decryptedBearer = bearerToken.decrypt() ?: run {
            val throwable = Throwable(message = "Decryption failed")
            Telemetry.error(tag = TAG, message = "Unable to decrypt tokens", throwable = throwable)
            return@withContext throwable.toJobResult()
        }

        when (val result = httpClient.post<String, String>(
            request = HttpRequest(
                url = URL.Logout,
                headerMap = job.toHeaderMap(),
            ),
            body = decryptedBearer.refreshToken
        )) {
            is HttpResult.Error -> {
                if (result.error !is UnauthorizedException) {
                    Telemetry.error(tag = TAG, message = "Unable to post logout", throwable = result.error)
                    return@withContext result.error.toJobResult()
                }
                Telemetry.info(tag = TAG, message = "The server already ended the session of user $userUuid")
            }

            is HttpResult.Success -> Unit
        }

        database.safeTransaction {
            deleteSession(userUuid = userUuid)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to delete session", throwable = it)
            return@withContext it.toJobResult()
        }
        Telemetry.info(tag = TAG, message = "Successful logout")
        JobResult.Success
    }

    override suspend fun getBearerToken(userUuid: Uuid): BearerToken? = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            getSessionBearerToken(userUuid = userUuid)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to get token", throwable = it)
        }.getOrNull()?.decrypt()
    }

    override suspend fun clearCurrentUser() = withContext(context = Dispatcher.IO) {
        swapUser(userUuid = null)
        Unit
    }

    override fun observeSessionActive(userUuid: Uuid): Flow<Boolean> =
        sessionDao.getSession(userUuid = userUuid)
            .asFlow { it.expiredAt == null }
            .map { it.firstOrNull() ?: false }
            .distinctUntilChanged()
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the session of user $userUuid", throwable = it)
                emit(value = false)
            }

    override suspend fun refreshBearerToken(userUuid: Uuid, refreshToken: String): BearerToken? = withContext(context = Dispatcher.IO) {
        if (!observeSessionActive(userUuid = userUuid).first()) {
            Telemetry.info(tag = TAG, message = "Not refreshing the session of user $userUuid, which is expired or missing")
            return@withContext null
        }
        val bearer = when (val result = httpClient.post<String, BearerToken>(
            request = HttpRequest(url = URL.RefreshTokens),
            body = refreshToken
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get new tokens", throwable = result.error)
                if (result.error is UnauthorizedException) expireSession(userUuid = userUuid)
                return@withContext null
            }

            is HttpResult.Success -> result.data
        }
        Telemetry.info(tag = TAG, message = "Successfully fetched new tokens")

        val encryptedBearer = bearer.encrypt() ?: run {
            Telemetry.error(tag = TAG, message = "Unable to encrypt tokens")
            return@withContext null
        }

        val result = database.safeTransaction {
            updateSessionTokens(
                bearerToken = encryptedBearer,
                userUuid = userUuid,
            )
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to update session tokens", throwable = it)
        }.getOrDefault(defaultValue = false)
        if (!result) return@withContext null

        Telemetry.info(tag = TAG, message = "Updated session for user $userUuid")
        bearer
    }

    /**
     * Starts checking [credentials] against the verifier stored on the device, in [scope].
     * Looks the session up by username and compares the password's derived verifier with the decrypted stored one, in constant time. A session without a verifier matches no password.
     *
     * @param credentials The user's login credentials to verify against the local database.
     * @return The running check, which completes with `true` if the password matches the stored verifier, `false` otherwise.
     */
    private fun matchStoredVerifier(credentials: UserCredentials): Deferred<Boolean> = scope.async(context = Dispatcher.IO) {
        val session = sessionDao.getSessionByUsername(username = credentials.username).awaitAsOneOrNull() ?: return@async false
        val storedVerifier = session.verifier ?: run {
            Telemetry.info(tag = TAG, message = "No verifier stored for the session of user ${session.userUuid}")
            return@async false
        }
        val decryptedVerifier = decrypt(content = storedVerifier) ?: return@async false
        val verifier = credentials.deriveVerifier(salt = session.salt) ?: run {
            Telemetry.error(tag = TAG, message = "Unable to derive the credentials verifier")
            return@async false
        }
        verifier.contentEqualsInConstantTime(other = decryptedVerifier)
    }

    /**
     * Logs the user in from the session stored on the device, if [verifierMatch] completes with `true`.
     * A match cancels the user's pending logout on the [Scheduler], which keeps the stored session, and sets the user as the current one.
     *
     * @param credentials The user's login credentials.
     * @param verifierMatch The check of [credentials] against the stored verifier.
     * @return [LoginResult.Success] with the cached [User] if a match is found, [LoginResult.MethodNotAllowed] if it is but the stored account can't log in with a password, or [LoginResult.NoConnection] otherwise.
     */
    private suspend fun loginOffline(credentials: UserCredentials, verifierMatch: Deferred<Boolean>): LoginResult {
        if (!verifierMatch.await()) return LoginResult.NoConnection
        val user = getUserByUsername(username = credentials.username) ?: return LoginResult.NoConnection
        if (!allows(userUuid = user.uuid, loginMethod = LoginMethod.PASSWORD)) return LoginResult.MethodNotAllowed
        val job = Job(
            userUuid = user.uuid,
            entityType = EntityType.ACCOUNT,
            type = Job.Type.DELETE
        )
        scheduler.cancel(job = job)
        swapUser(userUuid = user.uuid.toString())
        return LoginResult.Success(user = user)
    }

    /**
     * Checks if the account stored on the device for the user with [userUuid] can log in with [loginMethod].
     *
     * @param userUuid The unique identifier of the user the account belongs to.
     * @param loginMethod The login method to check.
     * @return `true` if the stored account has [loginMethod] among its login methods, `false` if it doesn't or no account is stored.
     */
    private suspend fun allows(userUuid: Uuid, loginMethod: LoginMethod): Boolean = database.safeTransaction {
        accountDao.getAccount(userUuid = userUuid).awaitAsOneOrNull()?.toAccount()?.loginMethods?.contains(element = loginMethod) == true
    }.getOrDefault(defaultValue = false)

    /**
     * Logs the user of [tagLogin] in from the session stored on the device, if its secret and PIN match the verifiers stored by the last login with that tag.
     * A wrong PIN is counted, and the verifiers are deleted once the count reaches [ServerConfigs.maxPinAttempts]. A match clears the count,
     * cancels the user's pending logout on the [Scheduler], which keeps the stored session, and sets the user as the current one.
     *
     * A tag that fails the check of the registered codes logging in to the account, which are the ones stored on this device, is refused.
     *
     * @param tagLogin The user, the secret of the tag, the PIN, if any, and the serial number of the tag and the place it was tapped in, if known.
     * @return [LoginResult.Success] with the cached [User], [LoginResult.WrongCredentials] when the tag fails the check of the registered codes, [LoginResult.PinRefused] when the PIN is missing or wrong, [LoginResult.TooManyAttempts] on the last wrong PIN, or [LoginResult.NoConnection] when the tag matches no stored session or the stored account can't log in with a tag.
     */
    private suspend fun loginOfflineWithTag(tagLogin: TagLogin): LoginResult {
        val userUuid = tagLogin.userUuid
        if (!allows(userUuid = userUuid, loginMethod = LoginMethod.TAG)) return LoginResult.NoConnection
        val session = database.safeTransaction {
            sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()
        }.getOrNull() ?: return LoginResult.NoConnection
        val tagVerifier = session.tagVerifier?.let { decrypt(content = it) } ?: return LoginResult.NoConnection
        val verifier = deriveKey(password = tagLogin.secret, salt = session.salt) ?: return LoginResult.NoConnection
        if (!verifier.contentEqualsInConstantTime(other = tagVerifier)) return LoginResult.NoConnection

        val check = registeredCodeRepository.checkCode(
            type = RegisteredCode.Type.NFC,
            identifier = tagLogin.identifier,
            instruction = RegisteredCode.Instruction.OPEN,
            entityType = EntityType.ACCOUNT,
            entityUuid = userUuid,
            latitude = tagLogin.latitude,
            longitude = tagLogin.longitude
        )
        if (check != RegisteredCodeCheck.PASSED) {
            Telemetry.error(tag = TAG, message = "Rejected offline tag login of user $userUuid, whose tag failed the registered code check: $check")
            return LoginResult.WrongCredentials
        }

        session.tagPinVerifier?.let { stored ->
            val pin = tagLogin.pin ?: return LoginResult.PinRefused(failure = PinFailure.Required)
            val tagPinVerifier = decrypt(content = stored) ?: return LoginResult.NoConnection
            val pinVerifier = deriveKey(password = "${tagLogin.secret}:$pin", salt = session.salt) ?: return LoginResult.NoConnection
            if (!pinVerifier.contentEqualsInConstantTime(other = tagPinVerifier)) {
                val remainingAttempts = ServerConfigs.value.maxPinAttempts.coerceAtLeast(minimumValue = 1) - session.tagAttempts - 1
                database.safeTransaction {
                    if (remainingAttempts <= 0) sessionDao.clearSessionTagVerifiers(userUuid = userUuid) else sessionDao.countSessionTagAttempt(userUuid = userUuid)
                }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to count the wrong PIN of user $userUuid", throwable = it)
                }
                if (remainingAttempts > 0) return LoginResult.PinRefused(failure = PinFailure.WrongPin(remainingAttempts = remainingAttempts))
                Telemetry.error(tag = TAG, message = "Deleted the tag verifiers of user $userUuid after too many wrong PINs")
                return LoginResult.TooManyAttempts
            }
        }

        val user = database.safeTransaction {
            sessionDao.clearSessionTagAttempts(userUuid = userUuid)
            userDao.getUser(userUuid = userUuid).awaitAsOneOrNull()?.toUser()
        }.getOrNull() ?: return LoginResult.NoConnection
        val job = Job(
            userUuid = user.uuid,
            entityType = EntityType.ACCOUNT,
            type = Job.Type.DELETE
        )
        scheduler.cancel(job = job)
        swapUser(userUuid = user.uuid.toString())
        return LoginResult.Success(user = user)
    }

    /**
     * Derives the verifier of [credentials] under [salt] in [scope], and stores it encrypted in the session of [userUuid] if that session still has [salt] and no verifier.
     * The derivation outlives the caller; if the app stops first, the session keeps no verifier.
     *
     * @param credentials The credentials the verifier is derived from.
     * @param userUuid The unique identifier of the user whose session stores the verifier.
     * @param salt The salt of the session the verifier is derived for.
     */
    private fun storeVerifier(credentials: UserCredentials, userUuid: Uuid, salt: String) {
        scope.launch(context = Dispatcher.Default) {
            val verifier = credentials.deriveVerifier(salt = salt) ?: run {
                Telemetry.error(tag = TAG, message = "Unable to derive the credentials verifier")
                return@launch
            }
            val encryptedVerifier = encrypt(content = verifier) ?: return@launch
            val stored = database.safeTransaction {
                sessionDao.setSessionVerifier(verifier = encryptedVerifier, userUuid = userUuid, salt = salt) > 0
            }.onFailure {
                Telemetry.error(tag = TAG, message = "Unable to store session verifier", throwable = it)
            }.getOrDefault(defaultValue = false)
            if (stored) Telemetry.info(tag = TAG, message = "Stored session verifier for user $userUuid")
            else Telemetry.info(tag = TAG, message = "Session of user $userUuid changed before its verifier was stored")
        }
    }

    /**
     * Derives the verifiers of the secret of [tagLogin], and of the secret with its PIN when it has one, under [salt] in [scope],
     * and stores them encrypted in the session of its user if that session still has [salt].
     * The derivation outlives the caller; if the app stops first, the session keeps no tag verifiers.
     *
     * @param tagLogin The tag login the verifiers are derived from.
     * @param salt The salt of the session the verifiers are derived for.
     */
    private fun storeTagVerifiers(tagLogin: TagLogin, salt: String) {
        scope.launch(context = Dispatcher.Default) {
            val tagVerifier = deriveKey(password = tagLogin.secret, salt = salt)?.let { encrypt(content = it) } ?: run {
                Telemetry.error(tag = TAG, message = "Unable to derive the tag verifier")
                return@launch
            }
            val tagPinVerifier = tagLogin.pin?.let { pin ->
                deriveKey(password = "${tagLogin.secret}:$pin", salt = salt)?.let { encrypt(content = it) } ?: run {
                    Telemetry.error(tag = TAG, message = "Unable to derive the tag PIN verifier")
                    return@launch
                }
            }
            val stored = database.safeTransaction {
                sessionDao.setSessionTagVerifiers(tagVerifier = tagVerifier, tagPinVerifier = tagPinVerifier, userUuid = tagLogin.userUuid, salt = salt) > 0
            }.onFailure {
                Telemetry.error(tag = TAG, message = "Unable to store session tag verifiers", throwable = it)
            }.getOrDefault(defaultValue = false)
            if (stored) Telemetry.info(tag = TAG, message = "Stored session tag verifiers for user ${tagLogin.userUuid}")
            else Telemetry.info(tag = TAG, message = "Session of user ${tagLogin.userUuid} changed before its tag verifiers were stored")
        }
    }

    /**
     * Stores the user, account and session of a successful login under a fresh random salt, and sets the user as the current one.
     *
     * @param result The successful authentication result containing user details and tokens.
     * @return The stored [UserSession], or `null` if it could not be encrypted or stored.
     */
    private suspend fun openSession(result: Authentication): UserSession? {
        val userSession = getUserSession(result = result) ?: run {
            Telemetry.error(tag = TAG, message = "Unable to get user session")
            return null
        }
        val user = database.safeTransaction {
            saveUserAndSession(userSession = userSession)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to save user and session", throwable = it)
        }.getOrNull()
        swapUser(userUuid = result.user.uuid.toString())
        return userSession.takeIf { user != null }
    }

    /**
     * Get a [UserSession] under a fresh random salt, encrypting the access and refresh tokens.
     *
     * @param result The successful authentication result containing user details and tokens.
     * @return The [UserSession] instance if successful, or null if encryption fails.
     */
    private suspend fun getUserSession(result: Authentication): UserSession? {
        val salt = uuid().toString()
        val encryptedBearer = result.bearer.encrypt() ?: run {
            Telemetry.error(tag = TAG, message = "Unable to encrypt tokens")
            return null
        }
        return UserSession(
            user = result.user,
            account = result.account,
            salt = salt,
            accessToken = encryptedBearer.accessToken,
            refreshToken = encryptedBearer.refreshToken
        )
    }

    /**
     * Persists an authenticated user session.
     *
     * @param userSession The user and session to persist.
     * @return The [User] instance if successful, or null if the database operation fails.
     */
    private suspend fun saveUserAndSession(userSession: UserSession): User? {
        if (!upsertUserAndSession(userSession = userSession)) return null
        Telemetry.info(tag = TAG, message = "Upserted user and session for user ${userSession.user.uuid}")
        return userSession.user
    }

    /**
     * Retrieves a user's session token from the local database.
     *
     * @param userUuid The unique identifier of the user whose session token is to be retrieved.
     * @return The [BearerToken] instance if a match is found, or null if no match is found.
     */
    private suspend fun getSessionBearerToken(userUuid: Uuid): BearerToken? =
        sessionDao.getSession(userUuid = userUuid).awaitAsOneOrNull()?.toBearerToken()

    /**
     * Retrieves a user from the local database by the username its session was opened with.
     *
     * @param username The username to look up.
     * @return The mapped [User] domain object, or `null` if no session matches.
     */
    private suspend fun getUserByUsername(username: String): User? =
        userDao.getUserByUsername(username = username).awaitAsOneOrNull()?.toUser()

    /**
     * Deletes a user session from the local database.
     *
     * @param userUuid The unique identifier of the user whose session should be deleted.
     * @return `true` if the session was successfully removed from the database; `false` if no rows were affected.
     */
    private suspend fun deleteSession(userUuid: Uuid): Boolean =
        sessionDao.deleteSession(userUuid = userUuid) > 0

    /**
     * Upserts a user, its account and a session in the local database.
     *
     * @param userSession The [UserSession] domain model containing the data to save.
     * @return `true` if the session was successfully upserted into the database; `false` if no rows were affected.
     */
    private suspend fun upsertUserAndSession(userSession: UserSession): Boolean =
        userDao.upsertUser(User = userSession.user.toUserSchema()) +
                accountDao.upsertAccount(Account = userSession.account.toAccountSchema()) +
                sessionDao.upsertSession(Session = userSession.toSessionSchema()) > 0

    /**
     * Updates the authentication session tokens for a specific user in the local database.
     *
     * @param bearerToken The new tokens to store.
     * @param userUuid The unique identifier of the user whose session is being updated.
     * @return `true` if the tokens were successfully updated; `false` if no rows were affected.
     */
    private suspend fun updateSessionTokens(
        bearerToken: BearerToken,
        userUuid: Uuid
    ): Boolean = sessionDao.updateSessionTokens(
        accessToken = bearerToken.accessToken,
        refreshToken = bearerToken.refreshToken,
        userUuid = userUuid,
    ) > 0

    /**
     * Marks a session as expired once the server refused its refresh token.
     *
     * @param userUuid The unique identifier of the user whose session was refused.
     */
    private suspend fun expireSession(userUuid: Uuid) {
        database.safeTransaction {
            sessionDao.expireSession(expiredAt = now(), userUuid = userUuid)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to mark the session of user $userUuid as expired", throwable = it)
        }
        Telemetry.info(tag = TAG, message = "Session of user $userUuid expired")
    }

    /**
     * Observes the unique identifier of the authenticated user.
     *
     * @return A [Flow] emitting the authenticated user's UUID, or null when no user is authenticated.
     */
    private fun observeCurrentUserUuid(): Flow<Uuid?> =
        flow { emitAll(flow = AppFile.preferences.cache()) }
            .map { cache -> cache.orEmpty()[PreferencesFile.Key.CURRENT_USER] }
            .distinctUntilChanged()
            .map { it?.toUuid() }

    /**
     * Sets the authenticated user in storage.
     *
     * @param userUuid The unique identifier of the user to set as authenticated, or `null` to clear the current user.
     * @return The previous authenticated user UUID, or `null` if no user was previously authenticated.
     */
    private suspend fun swapUser(userUuid: String?): String? {
        val previousUser = AppFile.preferences.cache().value.orEmpty()[PreferencesFile.Key.CURRENT_USER]
        when (userUuid) {
            null -> {
                AppFile.preferences.save { it.orEmpty().minus(key = PreferencesFile.Key.CURRENT_USER) }
                Telemetry.info(tag = TAG, message = "Cleared authenticated user")
            }

            else -> {
                AppFile.preferences.save { it.orEmpty().plus(pair = (PreferencesFile.Key.CURRENT_USER to userUuid)) }
                Telemetry.info(tag = TAG, message = "Set authenticated user: $userUuid")
            }
        }
        return previousUser
    }

    companion object {
        private const val TAG = "AuthenticationGateway"
    }
}