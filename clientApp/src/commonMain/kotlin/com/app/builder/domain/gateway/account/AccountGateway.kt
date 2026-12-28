package com.app.builder.domain.gateway.account

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import io.ktor.http.HttpStatusCode
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.Header
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.URL
import com.app.builder.data.http.plugin.UnsuccessfulStatusException
import com.app.builder.data.http.post
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.gateway.authentication.PasswordResult
import com.app.builder.domain.gateway.authentication.toAccount
import com.app.builder.domain.gateway.authentication.toAccountSchema
import com.app.builder.domain.gateway.authentication.toPasswordResult
import com.app.builder.domain.gateway.authentication.toUserSchema
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.deleteStaleRows
import com.app.builder.domain.scheduler.mergePage
import com.app.builder.domain.scheduler.queueGet
import com.app.builder.domain.scheduler.syncCollection
import com.app.builder.domain.scheduler.syncItem
import database.AppDatabase

/**
 * Gateway implementation for Account Use Cases and Repository.
 * The accounts are synced in the background, while creating and updating one is an online call, since creating one carries a password.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for account data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class AccountGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): AccountUseCases, AccountRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the accounts table. */
    private val accountDao = database.accountQueries
    /** Query interface for the users table. */
    private val userDao = database.userQueries

    /** Whether the account can read the accounts of every user, rather than only its own. */
    private val canReadAccounts get() = account.hasPermission(permissionType = PermissionType.ACCOUNT, action = PermissionAction.READ)

    override fun observeAccounts(): Flow<List<Account>> = currentAccount.flatMapPermissions {
        val query = when {
            canReadAccounts -> accountDao.getAccounts()
            else -> accountDao.getAccount(userUuid = account.userUuid)
        }

        return@flatMapPermissions query
            .asFlow { it.toAccount() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.ACCOUNT) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe accounts", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeAccount(userUuid: Uuid): Flow<Account?> = currentAccount.flatMapPermissions {
        validateRead(userUuid = userUuid)?.let { return@flatMapPermissions flowOf(value = null) }

        return@flatMapPermissions accountDao.getAccount(userUuid = userUuid)
            .asFlow { it.toAccount() }
            .map { it.firstOrNull() }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe account", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun createAccount(registrationForm: RegistrationForm): PasswordResult<Account> = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.ACCOUNT, action = PermissionAction.CREATE)?.let { return@withContext PasswordResult.Failed }

        val newAccount = when (val result = httpClient.post<RegistrationForm, Account>(
            request = HttpRequest(url = URL.Register, headerMap = requestHeaderMap()),
            body = registrationForm
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to create account", throwable = result.error)
                return@withContext result.error.toPasswordResult()
            }

            is HttpResult.Success -> result.data
        }

        database.safeTransaction {
            if (userDao.getUser(userUuid = registrationForm.user.uuid).awaitAsOneOrNull() == null) {
                userDao.upsertUser(User = registrationForm.user.toUserSchema())
            }
            upsertAccountInDatabase(account = newAccount)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to save created account", throwable = it)
        }
        Telemetry.info(tag = TAG, message = "Successfully created account ${newAccount.userUuid}")
        PasswordResult.Success(data = newAccount)
    }

    override suspend fun updateAccount(account: Account): Account? = withContext(context = Dispatcher.IO) {
        val stored = accountDao.getAccountsByUserUuids(userUuids = listOf(account.userUuid)).awaitAsList().firstOrNull()
        this@AccountGateway.account.validateWrite(
            tag = TAG,
            permissionType = PermissionType.ACCOUNT,
            stored = true,
            deleted = account.deletedAt != null,
            storedDeleted = stored?.deletedAt != null
        )?.let { return@withContext null }

        val updated = when (val result = httpClient.post<Account, Account>(
            request = HttpRequest(url = URL.Accounts, headerMap = requestHeaderMap()),
            body = account
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to update account ${account.userUuid}", throwable = result.error)
                return@withContext null
            }

            is HttpResult.Success -> result.data
        }

        database.safeTransaction {
            upsertAccountInDatabase(account = updated)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to save updated account", throwable = it)
        }
        Telemetry.info(tag = TAG, message = "Successfully updated account ${updated.userUuid}")
        updated
    }

    override suspend fun resetPassword(userUuid: Uuid): String? = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)?.let { return@withContext null }

        when (val result = httpClient.post<String, String>(
            request = HttpRequest(url = URL.ResetPassword, headerMap = requestHeaderMap()),
            body = userUuid.toString()
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to reset the password of user $userUuid", throwable = result.error)
                null
            }

            is HttpResult.Success -> {
                Telemetry.info(tag = TAG, message = "Successfully reset the password of user $userUuid")
                result.data
            }
        }
    }

    override suspend fun resetPin(userUuid: Uuid): String? = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)?.let { return@withContext null }

        when (val result = httpClient.post<String, String>(
            request = HttpRequest(url = URL.ResetPin, headerMap = requestHeaderMap()),
            body = userUuid.toString()
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to reset the PIN of user $userUuid", throwable = result.error)
                null
            }

            is HttpResult.Success -> {
                Telemetry.info(tag = TAG, message = "Successfully reset the PIN of user $userUuid")
                scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.ACCOUNT, entityUuid = userUuid)
                result.data
            }
        }
    }

    override suspend fun createTag(userUuid: Uuid): TagResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)?.let { return@withContext TagResult.Failed }

        when (val result = httpClient.post<String, String>(
            request = HttpRequest(url = URL.CreateTag, headerMap = requestHeaderMap()),
            body = userUuid.toString()
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to create the tag of user $userUuid", throwable = result.error)
                when (val error = result.error) {
                    is UnsuccessfulStatusException if error.status == HttpStatusCode.Conflict -> TagResult.NotAllowed
                    else -> TagResult.Failed
                }
            }

            is HttpResult.Success -> {
                Telemetry.info(tag = TAG, message = "Successfully created the tag of user $userUuid")
                scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.ACCOUNT, entityUuid = userUuid)
                TagResult.Created(secret = result.data)
            }
        }
    }

    override suspend fun removeTag(userUuid: Uuid): Boolean = withContext(context = Dispatcher.IO) {
        if (userUuid != account.userUuid) account.validatePermission(tag = TAG, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)?.let { return@withContext false }

        when (val result = httpClient.post<String, String>(
            request = HttpRequest(url = URL.RemoveTag, headerMap = requestHeaderMap()),
            body = userUuid.toString()
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to remove the tag of user $userUuid", throwable = result.error)
                false
            }

            is HttpResult.Success -> {
                Telemetry.info(tag = TAG, message = "Successfully removed the tag of user $userUuid")
                scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.ACCOUNT, entityUuid = userUuid)
                true
            }
        }
    }

    override suspend fun syncAccounts() = withContext(context = Dispatcher.IO) {
        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.ACCOUNT)
    }

    override suspend fun syncAccount(userUuid: Uuid) = withContext(context = Dispatcher.IO) {
        validateRead(userUuid = userUuid)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.ACCOUNT, entityUuid = userUuid)
    }

    override suspend fun executeSyncAccounts(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.syncCollection<Account>(
            tag = TAG,
            name = "accounts",
            job = job,
            database = database,
            url = URL.Accounts,
            lastSyncKey = if (canReadAccounts) SyncFile.Key.ACCOUNTS_LAST_SYNC_UTC else SyncFile.Key.OWN_ACCOUNTS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeUnless { canReadAccounts },
            uuidOf = { it.userUuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncAccountsInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.ACCOUNT,
                    receivedUuids = receivedUuids,
                    getDeleted = { emptyList() },
                    getUuids = { if (canReadAccounts) accountDao.getAccountUserUuids().awaitAsList() else listOf(account.userUuid) },
                    delete = { accountDao.deleteAccountsByUserUuids(userUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncAccount(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        job.entityUuid?.let { validateRead(userUuid = it) }?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<Account>(
            tag = TAG,
            name = "account",
            job = job,
            database = database,
            url = URL.Accounts,
            save = { syncAccountsInDatabase(accounts = listOf(it)) }
        )
    }

    /**
     * Builds the request headers of an online call, made at the current time.
     *
     * @return The header map identifying the request and when it was made.
     */
    private fun requestHeaderMap(): Map<Header, String> = mapOf(
        Header.RequestUuid to uuid().toString(),
        Header.RequestUtc to now().toString()
    )

    /**
     * Saves the accounts that have no local row, or that are not older than it.
     *
     * @param accounts The accounts to save.
     */
    private suspend fun syncAccountsInDatabase(accounts: List<Account>) = mergePage(
        items = accounts,
        uuidOf = { it.userUuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { userUuids -> accountDao.getAccountsByUserUuids(userUuids = userUuids).awaitAsList().map { it.userUuid to it.modifiedAt } },
        upsert = { upsertAccountInDatabase(account = it) }
    )

    /**
     * Inserts or updates an account in the local database.
     *
     * @param account The [Account] domain model containing the details to save.
     * @return `true` if the account record was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertAccountInDatabase(account: Account): Boolean =
        accountDao.upsertAccount(Account = account.toAccountSchema()) > 0

    /**
     * Validates that the current user can read the account of the user with the given [userUuid].
     * Reading the current user's account requires no permission, while reading any other account requires [PermissionAction.READ].
     *
     * @param userUuid The UUID of the user whose account is read.
     * @return The denial failure if the current user cannot read the account, `null` otherwise.
     */
    private fun validateRead(userUuid: Uuid): Throwable? =
        if (userUuid == account.userUuid) null else account.validatePermission(tag = TAG, permissionType = PermissionType.ACCOUNT, action = PermissionAction.READ)

    companion object {
        private const val TAG = "AccountGateway"
    }
}
