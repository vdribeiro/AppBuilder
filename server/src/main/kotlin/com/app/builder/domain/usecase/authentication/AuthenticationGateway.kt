package com.app.builder.domain.usecase.authentication

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.update
import org.jetbrains.exposed.v1.r2dbc.upsert
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.kotlin.toEnumOrNull
import com.app.builder.core.locale.now
import com.app.builder.core.security.contentEqualsInConstantTime
import com.app.builder.core.security.createRefreshToken
import com.app.builder.core.security.createTagSecret
import com.app.builder.core.security.createTemporaryPassword
import com.app.builder.core.security.createTemporaryPin
import com.app.builder.core.security.hashPassword
import com.app.builder.core.security.hashRefreshToken
import com.app.builder.core.security.hashTagSecret
import com.app.builder.core.security.uuid
import com.app.builder.core.security.verifyPassword
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.LoginAttemptTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.database.table.UserSessionTable
import com.app.builder.data.database.table.UserTable
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier
import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.authentication.BearerToken
import com.app.builder.domain.authentication.PasswordChange
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.authentication.PinChange
import com.app.builder.domain.authentication.PinFailure
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.TemporaryPasswordChange
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.permission.UserAccess
import com.app.builder.domain.permission.createAccessToken
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registeredcode.RegisteredCodeCheck
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.registeredcode.RegisteredCodeUseCases
import com.app.builder.domain.user.User

/**
 * Gateway implementation for authentication use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property registeredCodeUseCases The use cases checking the tag of a tag login against the registered codes.
 */
class AuthenticationGateway(
    private val database: R2dbcDatabase,
    private val registeredCodeUseCases: RegisteredCodeUseCases
): AuthenticationUseCases {

    override suspend fun register(registrationForm: RegistrationForm): RegisterOutcome = withContext(context = Dispatcher.IO) {
        val user = registrationForm.user
        val account = registrationForm.account
        if (account.userUuid != user.uuid) {
            Telemetry.error(tag = TAG, message = "Rejected registration for user ${user.uuid} with an account of user ${account.userUuid}")
            return@withContext RegisterOutcome.Invalid
        }
        if (account.loginMethods.isEmpty()) {
            Telemetry.error(tag = TAG, message = "Rejected registration for user ${user.uuid} without any login method")
            return@withContext RegisterOutcome.Invalid
        }
        validatePassword(password = registrationForm.password)?.let {
            Telemetry.error(tag = TAG, message = "Rejected registration for user ${user.uuid} with an invalid password")
            return@withContext RegisterOutcome.InvalidPassword(failure = it)
        }
        val password = hashPassword(password = registrationForm.password) ?: return@withContext RegisterOutcome.Error

        val outcome = database.safeTransaction {
            val accountExists = UserAccountTable.selectAll()
                .where { (UserAccountTable.userUuid eq user.uuid) or (UserAccountTable.username eq account.username) }
                .firstOrNull() != null
            if (accountExists) {
                Telemetry.error(tag = TAG, message = "Rejected registration for user ${user.uuid}, the user already has an account or the username is taken")
                return@safeTransaction RegisterOutcome.Conflict
            }

            val userExists = UserTable.selectAll()
                .where { UserTable.uuid eq user.uuid }
                .firstOrNull() != null
            if (!userExists) {
                UserTable.insert {
                    it[UserTable.uuid] = user.uuid
                    it[UserTable.createdAt] = user.createdAt
                    it[UserTable.modifiedAt] = user.modifiedAt
                    it[UserTable.receivedAt] = now()
                    it[UserTable.deletedAt] = user.deletedAt
                    it[UserTable.name] = user.name
                    it[UserTable.avatar] = user.avatar
                }
            }

            UserAccountTable.insert {
                it[UserAccountTable.userUuid] = account.userUuid
                it[UserAccountTable.modifiedAt] = account.modifiedAt
                it[UserAccountTable.receivedAt] = now()
                it[UserAccountTable.deletedAt] = account.deletedAt
                it[UserAccountTable.username] = account.username
                it[UserAccountTable.passwordHash] = password
                it[UserAccountTable.permissions] = encode(value = account.permissions).orEmpty()
                it[UserAccountTable.loginMethods] = encode(value = account.loginMethods).orEmpty()
                it[UserAccountTable.minTagLoginTier] = account.minTagLoginTier.name
            }
            RegisterOutcome.Success
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to register an account for user ${user.uuid}", throwable = it)
        }.getOrDefault(defaultValue = RegisterOutcome.Error)

        return@withContext outcome
    }

    override suspend fun login(credentials: UserCredentials): LoginOutcome = withContext(context = Dispatcher.IO) {
        val now = now()
        val locked = database.safeTransaction {
            LoginAttemptTable.selectAll()
                .where { LoginAttemptTable.username eq credentials.username }
                .firstOrNull()
                ?.get(LoginAttemptTable.lockedAt)
                ?.let { now < it + ServerConfigs.value.loginLockDuration.milliseconds } == true
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get login attempts", throwable = it)
            return@withContext LoginOutcome.Error
        }
        if (locked) {
            Telemetry.error(tag = TAG, message = "Rejected login for locked username")
            return@withContext LoginOutcome.Locked
        }

        val row = database.safeTransaction {
            (UserAccountTable innerJoin UserTable)
                .selectAll()
                .where { UserAccountTable.username eq credentials.username }
                .firstOrNull()
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get account", throwable = it)
            return@withContext LoginOutcome.Error
        }

        val storedHash = row?.let { runCatching { it[UserAccountTable.passwordHash] }.getOrNull() ?: return@withContext LoginOutcome.Error }
        if (!verifyPassword(password = credentials.password, hash = storedHash) || row == null) {
            recordLoginFailure(username = credentials.username, now = now)
            return@withContext LoginOutcome.Rejected
        }
        clearLoginFailures(username = credentials.username)

        val user = runCatching { row.toUser() }.getOrNull() ?: return@withContext LoginOutcome.Error
        val account = runCatching { row.toAccount() }.getOrNull() ?: return@withContext LoginOutcome.Error
        if (account.deletedAt != null) {
            Telemetry.error(tag = TAG, message = "Rejected login for disabled account of user ${user.uuid}")
            return@withContext LoginOutcome.Disabled
        }
        if (LoginMethod.PASSWORD !in account.loginMethods) {
            Telemetry.error(tag = TAG, message = "Rejected login of user ${user.uuid}, who can't log in with a password")
            return@withContext LoginOutcome.NotAllowed
        }
        row[UserAccountTable.temporaryPasswordExpiresAt]?.let { expiresAt ->
            if (expiresAt < now) {
                Telemetry.error(tag = TAG, message = "Rejected login with the expired temporary password of user ${user.uuid}")
                return@withContext LoginOutcome.Rejected
            }
            Telemetry.info(tag = TAG, message = "Asked user ${user.uuid} to replace the temporary password")
            return@withContext LoginOutcome.PasswordChangeRequired
        }

        val authentication = openSession(user = user, account = account, now = now) ?: return@withContext LoginOutcome.Error
        LoginOutcome.Success(authentication = authentication)
    }

    override suspend fun loginWithTag(tagLogin: TagLogin): TagLoginOutcome = withContext(context = Dispatcher.IO) {
        val now = now()
        val row = database.safeTransaction {
            (UserAccountTable innerJoin UserTable)
                .selectAll()
                .where { UserAccountTable.userUuid eq tagLogin.userUuid }
                .firstOrNull()
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get account", throwable = it)
            return@withContext TagLoginOutcome.Error
        }

        val storedHash = row?.get(UserAccountTable.tagHash)
        if (row == null || storedHash == null || !hashTagSecret(secret = tagLogin.secret).contentEqualsInConstantTime(other = storedHash)) {
            Telemetry.error(tag = TAG, message = "Rejected tag login for user ${tagLogin.userUuid}")
            return@withContext TagLoginOutcome.Rejected
        }

        val user = runCatching { row.toUser() }.getOrNull() ?: return@withContext TagLoginOutcome.Error
        val account = runCatching { row.toAccount() }.getOrNull() ?: return@withContext TagLoginOutcome.Error
        if (LoginMethod.TAG !in account.loginMethods) {
            Telemetry.error(tag = TAG, message = "Rejected tag login of user ${user.uuid}, who can't log in with a tag")
            return@withContext TagLoginOutcome.Rejected
        }
        val registeredCodeCheck = if (ServerFlags.value.registeredCodes) {
            val check = registeredCodeUseCases.checkRegisteredCode(
                type = RegisteredCode.Type.NFC,
                identifier = tagLogin.identifier,
                instruction = RegisteredCode.Instruction.OPEN,
                entityType = EntityType.ACCOUNT,
                entityUuid = user.uuid,
                latitude = tagLogin.latitude,
                longitude = tagLogin.longitude
            )
            val result = (check as? Outcome.Success)?.data ?: return@withContext TagLoginOutcome.Error
            if (result == RegisteredCodeCheck.UNREGISTERED) {
                Telemetry.error(tag = TAG, message = "Rejected tag login of user ${user.uuid}, whose tag is not one of the registered ones")
                return@withContext TagLoginOutcome.Rejected
            }
            result
        } else RegisteredCodeCheck.PASSED
        if (account.deletedAt != null) {
            Telemetry.error(tag = TAG, message = "Rejected tag login for disabled account of user ${user.uuid}")
            return@withContext TagLoginOutcome.Disabled
        }
        if (row[UserAccountTable.temporaryPasswordExpiresAt] != null) {
            Telemetry.error(tag = TAG, message = "Rejected tag login of user ${user.uuid}, whose temporary password has to be replaced")
            return@withContext TagLoginOutcome.PasswordChangeRequired
        }

        if (row[UserAccountTable.pinAttempts] >= ServerConfigs.value.maxPinAttempts.coerceAtLeast(minimumValue = 1)) {
            Telemetry.error(tag = TAG, message = "Rejected tag login of user ${user.uuid}, locked after too many wrong PINs")
            return@withContext TagLoginOutcome.Locked
        }

        val pinHash = row[UserAccountTable.pinHash]
        if (account.minTagLoginTier == TagLoginTier.PIN || pinHash != null) {
            if (pinHash == null) return@withContext TagLoginOutcome.InvalidPin(failure = PinFailure.NotSet)
            val pin = tagLogin.pin ?: return@withContext TagLoginOutcome.InvalidPin(failure = PinFailure.Required)
            when (val check = checkPin(account = row, pin = pin)) {
                PinCheck.Verified -> Unit
                is PinCheck.Wrong -> return@withContext TagLoginOutcome.InvalidPin(failure = PinFailure.WrongPin(remainingAttempts = check.remainingAttempts))
                PinCheck.Locked -> return@withContext TagLoginOutcome.Locked
                PinCheck.Error -> return@withContext TagLoginOutcome.Error
            }
        }

        val authentication = openSession(user = user, account = account, now = now) ?: return@withContext TagLoginOutcome.Error
        if (registeredCodeCheck != RegisteredCodeCheck.PASSED) Telemetry.error(tag = TAG, message = "Tag login of user ${user.uuid} with a failed registered code check: $registeredCodeCheck")
        TagLoginOutcome.Success(authentication = authentication, check = registeredCodeCheck)
    }

    override suspend fun createTag(userUuid: Uuid): Outcome<String> = withContext(context = Dispatcher.IO) {
        val secret = createTagSecret() ?: return@withContext Outcome.Error
        val now = now()
        database.safeTransaction {
            val loginMethods = UserAccountTable.select(UserAccountTable.loginMethods)
                .where { UserAccountTable.userUuid eq userUuid }
                .firstOrNull()
                ?.get(UserAccountTable.loginMethods)
                ?: return@safeTransaction Outcome.NotFound
            if (LoginMethod.TAG !in decode<Set<LoginMethod>>(value = loginMethods).orEmpty()) {
                Telemetry.error(tag = TAG, message = "Rejected the tag of user $userUuid, who can't log in with a tag")
                return@safeTransaction Outcome.Conflict
            }
            UserAccountTable.update(where = { UserAccountTable.userUuid eq userUuid }) {
                it[UserAccountTable.tagHash] = hashTagSecret(secret = secret)
                it[UserAccountTable.tagCreatedAt] = now
                it[UserAccountTable.receivedAt] = now
            }
            Outcome.Success(data = secret)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to create the tag of user $userUuid", throwable = it)
        }.getOrDefault(defaultValue = Outcome.Error)
    }

    override suspend fun deleteTag(userUuid: Uuid): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val now = now()
        database.safeTransaction {
            val updated = UserAccountTable.update(where = { UserAccountTable.userUuid eq userUuid }) {
                it[UserAccountTable.tagHash] = null
                it[UserAccountTable.tagCreatedAt] = null
                it[UserAccountTable.pinHash] = null
                it[UserAccountTable.pinSetAt] = null
                it[UserAccountTable.pinAttempts] = 0
                it[UserAccountTable.receivedAt] = now
            } > 0
            if (updated) Outcome.Success(data = Unit) else Outcome.NotFound
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to delete the tag of user $userUuid", throwable = it)
        }.getOrDefault(defaultValue = Outcome.Error)
    }

    override suspend fun changePin(pinChange: PinChange): PinChangeOutcome = withContext(context = Dispatcher.IO) {
        val pin = pinChange.pin
        if (pin != null && (pin.length != TagLogin.PIN_LENGTH || pin.any { it !in '0'..'9' })) return@withContext PinChangeOutcome.InvalidPin(failure = PinFailure.Invalid)
        val now = now()

        val [session, account] = getSessionAndAccount(refreshToken = pinChange.refreshToken, now = now).getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get session and account", throwable = it)
            return@withContext PinChangeOutcome.Error
        } ?: return@withContext PinChangeOutcome.Rejected

        val userUuid = session[UserSessionTable.userUuid]
        if (account[UserAccountTable.deletedAt] != null) {
            Telemetry.error(tag = TAG, message = "Rejected PIN change for disabled account of user $userUuid")
            return@withContext PinChangeOutcome.Rejected
        }
        if (pin != null && account[UserAccountTable.tagHash] == null) return@withContext PinChangeOutcome.InvalidPin(failure = PinFailure.NoTag)
        if (pin == null && account[UserAccountTable.minTagLoginTier].toEnumOrNull<TagLoginTier>() != TagLoginTier.TAG) return@withContext PinChangeOutcome.InvalidPin(failure = PinFailure.RequiredByTier)

        if (account[UserAccountTable.pinHash] != null) {
            val currentPin = pinChange.currentPin ?: return@withContext PinChangeOutcome.InvalidPin(failure = PinFailure.Required)
            when (val check = checkPin(account = account, pin = currentPin)) {
                PinCheck.Verified -> Unit
                is PinCheck.Wrong -> return@withContext PinChangeOutcome.InvalidPin(failure = PinFailure.WrongPin(remainingAttempts = check.remainingAttempts))
                PinCheck.Locked -> return@withContext PinChangeOutcome.Locked
                PinCheck.Error -> return@withContext PinChangeOutcome.Error
            }
        }
        val pinHash = pin?.let { hashPassword(password = it) ?: return@withContext PinChangeOutcome.Error }

        database.safeTransaction {
            UserAccountTable.update(where = { UserAccountTable.userUuid eq userUuid }) {
                it[UserAccountTable.pinHash] = pinHash
                it[UserAccountTable.pinSetAt] = pinHash?.let { now }
                it[UserAccountTable.pinAttempts] = 0
                it[UserAccountTable.receivedAt] = now
            }
            PinChangeOutcome.Success(userUuid = userUuid)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to change the PIN of user $userUuid", throwable = it)
        }.getOrDefault(defaultValue = PinChangeOutcome.Error)
    }

    override suspend fun logout(refreshToken: String): Outcome<Uuid> = withContext(context = Dispatcher.IO) {
        val now = now()
        database.safeTransaction {
            val session = findSession(refreshToken = refreshToken, now = now) ?: return@safeTransaction null
            UserSessionTable.deleteWhere { UserSessionTable.uuid eq session[UserSessionTable.uuid] }
            session[UserSessionTable.userUuid]
        }.fold(
            onSuccess = { userUuid -> userUuid?.let { Outcome.Success(data = it) } ?: Outcome.Rejected },
            onFailure = {
                Telemetry.error(tag = TAG, message = "Unable to delete session", throwable = it)
                Outcome.Error
            }
        )
    }

    override suspend fun refreshTokens(refreshToken: String): Outcome<BearerToken> = withContext(context = Dispatcher.IO) {
        val now = now()

        val session = database.safeTransaction {
            findSession(refreshToken = refreshToken, now = now)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get session", throwable = it)
            return@withContext Outcome.Error
        } ?: return@withContext Outcome.Rejected

        val sessionUuid = session[UserSessionTable.uuid]
        if (session[UserSessionTable.expiresAt] < now) {
            database.safeTransaction {
                UserSessionTable.deleteWhere { UserSessionTable.uuid eq sessionUuid }
            }.onFailure {
                Telemetry.error(tag = TAG, message = "Unable to delete expired session", throwable = it)
            }
            return@withContext Outcome.Rejected
        }
        val userUuid = session[UserSessionTable.userUuid]

        val accountRow = database.safeTransaction {
            UserAccountTable.selectAll()
                .where { UserAccountTable.userUuid eq userUuid }
                .firstOrNull()
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get the account of user $userUuid", throwable = it)
            return@withContext Outcome.Error
        } ?: return@withContext Outcome.Rejected

        val access = UserAccess(
            permissions = decode<Permissions>(value = accountRow[UserAccountTable.permissions]) ?: return@withContext Outcome.Error,
            deletedAt = accountRow[UserAccountTable.deletedAt]
        )
        val expiresAt = listOfNotNull(
            now + ServerConfigs.value.refreshTokenValidity.milliseconds,
            access.deletedAt?.plus(ServerConfigs.value.deletedAccountSessionValidity.milliseconds)
        ).min()
        if (expiresAt < now) {
            database.safeTransaction {
                UserSessionTable.deleteWhere { UserSessionTable.uuid eq sessionUuid }
            }.onFailure {
                Telemetry.error(tag = TAG, message = "Unable to delete the session of disabled user $userUuid", throwable = it)
            }
            return@withContext Outcome.Rejected
        }
        val newAccessToken = createAccessToken(userUuid = userUuid, access = access) ?: return@withContext Outcome.Error

        val presentedHash = hashRefreshToken(refreshToken = refreshToken)
        val currentHash = session[UserSessionTable.refreshToken]
        val replayed = currentHash != presentedHash
        if (replayed) Telemetry.info(tag = TAG, message = "Refreshing session $sessionUuid with its previous refresh token")

        val newRefreshToken = createRefreshToken() ?: return@withContext Outcome.Error
        val rotated = database.safeTransaction {
            UserSessionTable.update(where = { (UserSessionTable.uuid eq sessionUuid) and (UserSessionTable.refreshToken eq currentHash) }) {
                it[UserSessionTable.refreshToken] = hashRefreshToken(refreshToken = newRefreshToken)
                if (!replayed) {
                    it[UserSessionTable.previousRefreshToken] = presentedHash
                    it[UserSessionTable.rotatedAt] = now
                }
                it[UserSessionTable.expiresAt] = expiresAt
            } > 0
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to update session", throwable = it)
            return@withContext Outcome.Error
        }
        if (!rotated) {
            Telemetry.info(tag = TAG, message = "Session $sessionUuid was rotated concurrently, refreshing it again")
            return@withContext refreshTokens(refreshToken = refreshToken)
        }

        Outcome.Success(
            data = BearerToken(
                accessToken = newAccessToken,
                refreshToken = newRefreshToken
            )
        )
    }

    override suspend fun changePassword(passwordChange: PasswordChange): PasswordChangeOutcome = withContext(context = Dispatcher.IO) {
        val [session, account] = getSessionAndAccount(refreshToken = passwordChange.refreshToken, now = now()).getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get session and account", throwable = it)
            return@withContext PasswordChangeOutcome.Error
        } ?: return@withContext PasswordChangeOutcome.Rejected

        val sessionUuid = session[UserSessionTable.uuid]
        val userUuid = session[UserSessionTable.userUuid]
        if (account[UserAccountTable.deletedAt] != null) {
            Telemetry.error(tag = TAG, message = "Rejected password change for disabled account of user $userUuid")
            return@withContext PasswordChangeOutcome.Rejected
        }
        validatePassword(password = passwordChange.newPassword)?.let { return@withContext PasswordChangeOutcome.InvalidPassword(failure = it) }

        when (val check = checkPassword(session = session, account = account, password = passwordChange.currentPassword)) {
            PasswordCheck.Verified -> Unit
            is PasswordCheck.Wrong -> return@withContext PasswordChangeOutcome.InvalidPassword(failure = PasswordFailure.WrongPassword(remainingAttempts = check.remainingAttempts))
            PasswordCheck.Ended -> return@withContext PasswordChangeOutcome.Rejected
            PasswordCheck.Error -> return@withContext PasswordChangeOutcome.Error
        }
        val password = hashPassword(password = passwordChange.newPassword) ?: return@withContext PasswordChangeOutcome.Error

        database.safeTransaction {
            UserAccountTable.update(where = { UserAccountTable.userUuid eq userUuid }) {
                it[UserAccountTable.passwordHash] = password
                it[UserAccountTable.temporaryPasswordExpiresAt] = null
            }
            UserSessionTable.update(where = { UserSessionTable.uuid eq sessionUuid }) {
                it[UserSessionTable.passwordAttempts] = 0
            }
            UserSessionTable.deleteWhere { (UserSessionTable.userUuid eq userUuid) and (UserSessionTable.uuid neq sessionUuid) }
            PasswordChangeOutcome.Success(userUuid = userUuid)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to change the password of user $userUuid", throwable = it)
        }.getOrDefault(defaultValue = PasswordChangeOutcome.Error)
    }

    override suspend fun resetPassword(userUuid: Uuid): PasswordResetOutcome = withContext(context = Dispatcher.IO) {
        val temporaryPassword = createTemporaryPassword(length = maxOf(TEMPORARY_PASSWORD_LENGTH, ServerConfigs.value.minPasswordLength))
        val hash = hashPassword(password = temporaryPassword) ?: return@withContext PasswordResetOutcome.Error
        val expiresAt = now() + ServerConfigs.value.temporaryPasswordValidity.milliseconds

        database.safeTransaction {
            val account = UserAccountTable.select(UserAccountTable.username, UserAccountTable.loginMethods)
                .where { UserAccountTable.userUuid eq userUuid }
                .firstOrNull()
                ?: return@safeTransaction PasswordResetOutcome.NotFound
            if (LoginMethod.PASSWORD !in decode<Set<LoginMethod>>(value = account[UserAccountTable.loginMethods]).orEmpty()) return@safeTransaction PasswordResetOutcome.NotAllowed
            val username = account[UserAccountTable.username]
            UserAccountTable.update(where = { UserAccountTable.userUuid eq userUuid }) {
                it[UserAccountTable.passwordHash] = hash
                it[UserAccountTable.temporaryPasswordExpiresAt] = expiresAt
                it[UserAccountTable.tagHash] = null
                it[UserAccountTable.tagCreatedAt] = null
                it[UserAccountTable.pinHash] = null
                it[UserAccountTable.pinSetAt] = null
                it[UserAccountTable.pinAttempts] = 0
                it[UserAccountTable.receivedAt] = now()
            }
            UserSessionTable.deleteWhere { UserSessionTable.userUuid eq userUuid }
            LoginAttemptTable.deleteWhere { LoginAttemptTable.username eq username }
            PasswordResetOutcome.Success(userUuid = userUuid, temporaryPassword = temporaryPassword)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to reset the password of user $userUuid", throwable = it)
        }.getOrDefault(defaultValue = PasswordResetOutcome.Error)
    }

    override suspend fun resetPin(userUuid: Uuid): PinResetOutcome = withContext(context = Dispatcher.IO) {
        val temporaryPin = createTemporaryPin(length = TagLogin.PIN_LENGTH)
        val hash = hashPassword(password = temporaryPin) ?: return@withContext PinResetOutcome.Error
        val now = now()

        database.safeTransaction {
            val account = UserAccountTable.select(UserAccountTable.tagHash)
                .where { UserAccountTable.userUuid eq userUuid }
                .firstOrNull()
                ?: return@safeTransaction PinResetOutcome.NotFound
            if (account[UserAccountTable.tagHash] == null) return@safeTransaction PinResetOutcome.NoTag
            UserAccountTable.update(where = { UserAccountTable.userUuid eq userUuid }) {
                it[UserAccountTable.pinHash] = hash
                it[UserAccountTable.pinSetAt] = now
                it[UserAccountTable.pinAttempts] = 0
                it[UserAccountTable.receivedAt] = now
            }
            PinResetOutcome.Success(userUuid = userUuid, temporaryPin = temporaryPin)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to reset the PIN of user $userUuid", throwable = it)
        }.getOrDefault(defaultValue = PinResetOutcome.Error)
    }

    override suspend fun changeTemporaryPassword(temporaryPasswordChange: TemporaryPasswordChange): TemporaryPasswordChangeOutcome = withContext(context = Dispatcher.IO) {
        val now = now()
        val username = temporaryPasswordChange.username
        val locked = database.safeTransaction {
            LoginAttemptTable.selectAll()
                .where { LoginAttemptTable.username eq username }
                .firstOrNull()
                ?.get(LoginAttemptTable.lockedAt)
                ?.let { now < it + ServerConfigs.value.loginLockDuration.milliseconds } == true
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get login attempts", throwable = it)
            return@withContext TemporaryPasswordChangeOutcome.Error
        }
        if (locked) {
            Telemetry.error(tag = TAG, message = "Rejected temporary password change for locked username")
            return@withContext TemporaryPasswordChangeOutcome.Locked
        }

        val row = database.safeTransaction {
            UserAccountTable.selectAll()
                .where { UserAccountTable.username eq username }
                .firstOrNull()
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get account", throwable = it)
            return@withContext TemporaryPasswordChangeOutcome.Error
        }

        if (!verifyPassword(password = temporaryPasswordChange.temporaryPassword, hash = row?.get(UserAccountTable.passwordHash)) || row == null) {
            recordLoginFailure(username = username, now = now)
            return@withContext TemporaryPasswordChangeOutcome.Rejected
        }
        clearLoginFailures(username = username)

        val userUuid = row[UserAccountTable.userUuid]
        val expiresAt = row[UserAccountTable.temporaryPasswordExpiresAt]
        if (expiresAt == null || expiresAt < now) {
            Telemetry.error(tag = TAG, message = "Rejected temporary password change of user $userUuid, whose password is not temporary or expired")
            return@withContext TemporaryPasswordChangeOutcome.Rejected
        }
        if (row[UserAccountTable.deletedAt] != null) {
            Telemetry.error(tag = TAG, message = "Rejected temporary password change for disabled account of user $userUuid")
            return@withContext TemporaryPasswordChangeOutcome.Disabled
        }
        validatePassword(password = temporaryPasswordChange.newPassword)?.let {
            return@withContext TemporaryPasswordChangeOutcome.InvalidPassword(failure = it)
        }
        val hash = hashPassword(password = temporaryPasswordChange.newPassword) ?: return@withContext TemporaryPasswordChangeOutcome.Error

        database.safeTransaction {
            val updated = UserAccountTable.update(where = { (UserAccountTable.userUuid eq userUuid) and UserAccountTable.temporaryPasswordExpiresAt.isNotNull() }) {
                it[UserAccountTable.passwordHash] = hash
                it[UserAccountTable.temporaryPasswordExpiresAt] = null
            } > 0
            if (updated) TemporaryPasswordChangeOutcome.Success(userUuid = userUuid) else TemporaryPasswordChangeOutcome.Rejected
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to replace the temporary password of user $userUuid", throwable = it)
        }.getOrDefault(defaultValue = TemporaryPasswordChangeOutcome.Error)
    }

    /**
     * Counts a failed login of [username], starting the count over when the last failure is older than [ServerConfigs.loginLockDuration],
     * and locks the username for [ServerConfigs.loginLockDuration] once the count reaches [ServerConfigs.maxLoginAttempts].
     * Deletes the counts of every username whose last failure and lock are both older than [ServerConfigs.loginLockDuration].
     *
     * @param username The username of the failed login.
     * @param now The time the login is handled at.
     */
    private suspend fun recordLoginFailure(username: String, now: Instant) {
        val lockDuration = ServerConfigs.value.loginLockDuration.milliseconds
        val maxAttempts = ServerConfigs.value.maxLoginAttempts.coerceAtLeast(minimumValue = 1)
        database.safeTransaction {
            val expired = now - lockDuration
            LoginAttemptTable.deleteWhere {
                (LoginAttemptTable.lastFailureAt less expired) and (LoginAttemptTable.lockedAt.isNull() or (LoginAttemptTable.lockedAt less expired))
            }
            val previous = LoginAttemptTable.selectAll()
                .where { LoginAttemptTable.username eq username }
                .firstOrNull()
                ?.takeIf { it[LoginAttemptTable.lastFailureAt] >= expired }
                ?.get(LoginAttemptTable.failures)
                ?: 0
            val failures = previous + 1
            LoginAttemptTable.upsert {
                it[LoginAttemptTable.username] = username
                it[LoginAttemptTable.failures] = if (failures >= maxAttempts) 0 else failures
                it[LoginAttemptTable.lastFailureAt] = now
                it[LoginAttemptTable.lockedAt] = if (failures >= maxAttempts) now else null
            }
            if (failures >= maxAttempts) Telemetry.error(tag = TAG, message = "Locked a username after $maxAttempts failed logins")
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to count a failed login", throwable = it)
        }
    }

    /**
     * Deletes the count of failed logins of [username].
     *
     * @param username The username of the successful login.
     */
    private suspend fun clearLoginFailures(username: String) {
        database.safeTransaction {
            LoginAttemptTable.deleteWhere { LoginAttemptTable.username eq username }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to clear the failed logins", throwable = it)
        }
    }

    /**
     * Checks if [password] can be set as the password of an account: not blank, at least [ServerConfigs.minPasswordLength] characters and at most [MAX_PASSWORD_BYTES] bytes.
     *
     * @param password The password to check.
     * @return Why the password can't be set, or `null` if it can.
     */
    private fun validatePassword(password: String): PasswordFailure? {
        val minLength = ServerConfigs.value.minPasswordLength
        return when {
            password.isBlank() || password.length < minLength -> PasswordFailure.TooShort(minLength = minLength)
            password.encodeToByteArray().size > MAX_PASSWORD_BYTES -> PasswordFailure.TooLong
            else -> null
        }
    }

    /**
     * Opens a new session of [user] and clears the wrong PINs of its account.
     *
     * @param user The user logging in.
     * @param account The account of [user].
     * @param now The time the login is handled at.
     * @return The [Authentication] with the tokens of the new session, or `null` if it failed.
     */
    private suspend fun openSession(user: User, account: Account, now: Instant): Authentication? {
        val newAccessToken = createAccessToken(userUuid = user.uuid, access = UserAccess(permissions = account.permissions, deletedAt = null)) ?: return null
        val newRefreshToken = createRefreshToken() ?: return null

        database.safeTransaction {
            UserSessionTable.insert {
                it[UserSessionTable.uuid] = uuid()
                it[UserSessionTable.userUuid] = user.uuid
                it[UserSessionTable.refreshToken] = hashRefreshToken(refreshToken = newRefreshToken)
                it[UserSessionTable.createdAt] = now
                it[UserSessionTable.expiresAt] = now + ServerConfigs.value.refreshTokenValidity.milliseconds
            }
            UserAccountTable.update(where = { (UserAccountTable.userUuid eq user.uuid) and (UserAccountTable.pinAttempts neq 0) }) {
                it[UserAccountTable.pinAttempts] = 0
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to insert session", throwable = it)
            return null
        }

        return Authentication(
            user = user,
            account = account,
            bearer = BearerToken(
                accessToken = newAccessToken,
                refreshToken = newRefreshToken
            )
        )
    }

    /**
     * Gets the unexpired session [refreshToken] belongs to, as [findSession] finds it, and the account of its user.
     *
     * @param refreshToken The refresh token presented by the client.
     * @param now The time the request is handled at.
     * @return The session row and the account row, `null` if either is missing or the session is expired, or a failure if the database failed.
     */
    private suspend fun getSessionAndAccount(refreshToken: String, now: Instant): Result<Pair<ResultRow, ResultRow>?> =
        database.safeTransaction {
            val session = findSession(refreshToken = refreshToken, now = now)
                ?.takeIf { it[UserSessionTable.expiresAt] >= now }
                ?: return@safeTransaction null
            val account = UserAccountTable.selectAll()
                .where { UserAccountTable.userUuid eq session[UserSessionTable.userUuid] }
                .firstOrNull()
                ?: return@safeTransaction null
            session to account
        }

    /**
     * Checks [pin] against the PIN of [account], counting it as an attempt of the account.
     * An account that gives [ServerConfigs.maxPinAttempts] wrong PINs without a successful login in between has its PIN locked.
     *
     * @param account The row of the account giving the PIN, which has one.
     * @param pin The PIN given.
     * @return The [PinCheck] telling whether the PIN is right.
     */
    private suspend fun checkPin(account: ResultRow, pin: String): PinCheck {
        val userUuid = account[UserAccountTable.userUuid]
        val maxAttempts = ServerConfigs.value.maxPinAttempts.coerceAtLeast(minimumValue = 1)
        val counted = database.safeTransaction {
            UserAccountTable.update(where = { (UserAccountTable.userUuid eq userUuid) and (UserAccountTable.pinAttempts less maxAttempts) }) {
                it[UserAccountTable.pinAttempts] = UserAccountTable.pinAttempts + 1
            } > 0
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to count the PIN attempt of user $userUuid", throwable = it)
            return PinCheck.Error
        }
        if (!counted) return PinCheck.Locked
        if (verifyPassword(password = pin, hash = account[UserAccountTable.pinHash])) return PinCheck.Verified

        val remainingAttempts = maxAttempts - account[UserAccountTable.pinAttempts] - 1
        if (remainingAttempts > 0) return PinCheck.Wrong(remainingAttempts = remainingAttempts)
        Telemetry.error(tag = TAG, message = "Locked the PIN of user $userUuid after $maxAttempts wrong PINs")
        return PinCheck.Locked
    }

    /**
     * Checks [password] against the password of [account], counting it as an attempt of [session].
     * A session that gives [ServerConfigs.maxPasswordAttempts] wrong passwords without a right one in between is ended.
     *
     * @param session The row of the session giving the password.
     * @param account The row of the account the session belongs to.
     * @param password The password given.
     * @return The [PasswordCheck] telling whether the password is right.
     */
    private suspend fun checkPassword(session: ResultRow, account: ResultRow, password: String): PasswordCheck {
        val sessionUuid = session[UserSessionTable.uuid]
        val maxAttempts = ServerConfigs.value.maxPasswordAttempts.coerceAtLeast(minimumValue = 1)
        val counted = database.safeTransaction {
            val counted = UserSessionTable.update(where = { (UserSessionTable.uuid eq sessionUuid) and (UserSessionTable.passwordAttempts less maxAttempts) }) {
                it[UserSessionTable.passwordAttempts] = UserSessionTable.passwordAttempts + 1
            } > 0
            if (!counted) UserSessionTable.deleteWhere { UserSessionTable.uuid eq sessionUuid }
            counted
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to count the password attempt of session $sessionUuid", throwable = it)
            return PasswordCheck.Error
        }
        if (!counted) return PasswordCheck.Ended

        if (verifyPassword(password = password, hash = account[UserAccountTable.passwordHash])) return PasswordCheck.Verified
        val ended = database.safeTransaction {
            UserSessionTable.deleteWhere { (UserSessionTable.uuid eq sessionUuid) and (UserSessionTable.passwordAttempts greaterEq maxAttempts) } > 0
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to end session $sessionUuid", throwable = it)
            return PasswordCheck.Error
        }
        if (!ended) return PasswordCheck.Wrong(remainingAttempts = (maxAttempts - session[UserSessionTable.passwordAttempts] - 1).coerceAtLeast(minimumValue = 1))
        Telemetry.error(tag = TAG, message = "Ended session $sessionUuid of user ${session[UserSessionTable.userUuid]} after $maxAttempts wrong passwords")
        return PasswordCheck.Ended
    }

    /**
     * Finds the session [refreshToken] belongs to, as its current refresh token or as the previous one within [ServerConfigs.refreshTokenGracePeriod] of its rotation.
     * The last operation is so that clients that miss the rotated pair can still recover.
     * A previous refresh token presented after that period deletes its session.
     *
     * @param refreshToken The refresh token presented by the client.
     * @param now The time the request is handled at.
     * @return The session row, or `null` if no session accepts [refreshToken].
     */
    private suspend fun findSession(refreshToken: String, now: Instant): ResultRow? {
        val hash = hashRefreshToken(refreshToken = refreshToken)
        UserSessionTable.selectAll()
            .where { UserSessionTable.refreshToken eq hash }
            .firstOrNull()
            ?.let { return it }

        val session = UserSessionTable.selectAll()
            .where { UserSessionTable.previousRefreshToken eq hash }
            .firstOrNull()
            ?: return null

        if (session[UserSessionTable.rotatedAt]?.let { now < it + ServerConfigs.value.refreshTokenGracePeriod.milliseconds } == true) return session

        val sessionUuid = session[UserSessionTable.uuid]
        UserSessionTable.deleteWhere { UserSessionTable.uuid eq sessionUuid }
        Telemetry.error(tag = TAG, message = "Deleted session $sessionUuid of user ${session[UserSessionTable.userUuid]}: previous refresh token reused after the grace period")
        return null
    }

    /**
     * Maps a database row to a [User] domain model.
     *
     * @receiver A row from [UserTable].
     * @return The mapped [User].
     */
    private fun ResultRow.toUser(): User = User(
        uuid = this[UserTable.uuid],
        modifiedAt = this[UserTable.modifiedAt],
        createdAt = this[UserTable.createdAt],
        deletedAt = this[UserTable.deletedAt],
        name = this[UserTable.name],
        avatar = this[UserTable.avatar]
    )

    /**
     * Maps a database row to an [Account] domain model. An unknown minimum tier maps to [TagLoginTier.PIN].
     *
     * @receiver A row from [UserAccountTable].
     * @return The mapped [Account].
     */
    private fun ResultRow.toAccount(): Account = Account(
        userUuid = this[UserAccountTable.userUuid],
        modifiedAt = this[UserAccountTable.modifiedAt],
        deletedAt = this[UserAccountTable.deletedAt],
        username = this[UserAccountTable.username],
        permissions = decode<Permissions>(value = this[UserAccountTable.permissions]).orEmpty(),
        loginMethods = decode<Set<LoginMethod>>(value = this[UserAccountTable.loginMethods]).orEmpty(),
        minTagLoginTier = this[UserAccountTable.minTagLoginTier].toEnumOrNull<TagLoginTier>() ?: TagLoginTier.PIN,
        tagCreatedAt = this[UserAccountTable.tagCreatedAt],
        pinSetAt = this[UserAccountTable.pinSetAt]
    )

    companion object {
        private const val TAG = "AuthenticationGateway"

        /** The longest password the hash takes into account, in bytes. */
        private const val MAX_PASSWORD_BYTES = 72

        /** The number of characters of a temporary password, unless [ServerConfigs.minPasswordLength] is higher. */
        private const val TEMPORARY_PASSWORD_LENGTH = 12
    }
}