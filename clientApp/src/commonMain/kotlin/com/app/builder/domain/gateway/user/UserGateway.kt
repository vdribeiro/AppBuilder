package com.app.builder.domain.gateway.user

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
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.gateway.account.validateWrite
import com.app.builder.domain.gateway.authentication.toUser
import com.app.builder.domain.gateway.authentication.toUserSchema
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.deleteStaleRows
import com.app.builder.domain.scheduler.mergePage
import com.app.builder.domain.scheduler.postItem
import com.app.builder.domain.scheduler.queueGet
import com.app.builder.domain.scheduler.syncCollection
import com.app.builder.domain.scheduler.syncItem
import com.app.builder.domain.user.User
import database.AppDatabase

/**
 * Gateway implementation for User Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for user data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class UserGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): UserUseCases, UserRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the users table. */
    private val userDao = database.userQueries

    /** Whether the account can read every user, rather than only its own. */
    private val canReadUsers get() = account.hasPermission(permissionType = PermissionType.USER, action = PermissionAction.READ)

    override fun observeUsers(): Flow<List<User>> = currentAccount.flatMapPermissions {
        val query = when {
            canReadUsers -> userDao.getUsers()
            else -> userDao.getUser(userUuid = account.userUuid)
        }

        return@flatMapPermissions query
            .asFlow { it.toUser() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.USER) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe users", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeUser(uuid: Uuid): Flow<User?> = currentAccount.flatMapPermissions {
        validateRead(uuid = uuid)?.let { return@flatMapPermissions flowOf(value = null) }

        return@flatMapPermissions userDao.getUser(userUuid = uuid)
            .asFlow { it.toUser() }
            .map { it.firstOrNull() }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe user", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun upsertUser(user: User) = withContext(context = Dispatcher.IO) {
        val stored = userDao.getUsersByUuids(userUuids = listOf(user.uuid)).awaitAsList().firstOrNull()
        account.validateWrite(
            tag = TAG,
            permissionType = PermissionType.USER,
            stored = stored != null || user.uuid == account.userUuid,
            deleted = user.deletedAt != null,
            storedDeleted = stored?.deletedAt != null,
            mine = user.uuid == account.userUuid
        )?.let { return@withContext }

        database.safeTransaction {
            upsertUserInDatabase(user = user)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert user", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = user.uuid,
            entityType = EntityType.USER,
            type = Job.Type.POST,
            payload = encode(value = user)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncUsers() = withContext(context = Dispatcher.IO) {
        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.USER)
    }

    override suspend fun syncUser(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        validateRead(uuid = uuid)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.USER, entityUuid = uuid)
    }

    override suspend fun executeSyncUsers(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.syncCollection<User>(
            tag = TAG,
            name = "users",
            job = job,
            database = database,
            url = URL.Users,
            lastSyncKey = if (canReadUsers) SyncFile.Key.USERS_LAST_SYNC_UTC else SyncFile.Key.OWN_USERS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeUnless { canReadUsers },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncUsersInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.USER,
                    receivedUuids = receivedUuids,
                    getDeleted = { userDao.getDeletedUsers().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { if (canReadUsers) userDao.getUserUuids().awaitAsList() else listOf(account.userUuid) },
                    delete = { userDao.deleteUsersByUuids(userUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncUser(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        job.entityUuid?.let { validateRead(uuid = it) }?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<User>(
            tag = TAG,
            name = "user",
            job = job,
            database = database,
            url = URL.Users,
            save = { syncUsersInDatabase(users = listOf(it)) }
        )
    }

    override suspend fun executeUpsertUser(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.postItem<User>(
            tag = TAG,
            name = "user",
            job = job,
            database = database,
            url = URL.Users,
            validate = { validateUpsert(user = it) },
            save = { syncUsersInDatabase(users = listOf(it)) }
        )
    }

    /**
     * Validates that the current user can read the user with the given [uuid].
     * Reading the current user requires no permission, while reading any other user requires [PermissionAction.READ].
     *
     * @param uuid The UUID of the user to read.
     * @return The denial failure if the current user cannot read the user, `null` otherwise.
     */
    private fun validateRead(uuid: Uuid): Throwable? =
        if (uuid == account.userUuid) null else account.validatePermission(tag = TAG, permissionType = PermissionType.USER, action = PermissionAction.READ)

    /**
     * Validates that the current user can upsert the given [user].
     * Deleting a user requires [PermissionAction.DELETE], upserting the current user requires [PermissionAction.EDIT] on its own rows, and upserting any other user requires [PermissionAction.CREATE] or [PermissionAction.EDIT].
     *
     * @param user The user to upsert.
     * @return The denial failure if the current user cannot upsert [user], `null` otherwise.
     */
    private fun validateUpsert(user: User): Throwable? = when {
        user.deletedAt != null -> account.validatePermission(tag = TAG, permissionType = PermissionType.USER, action = PermissionAction.DELETE)
        user.uuid == account.userUuid -> account.validatePermission(tag = TAG, permissionType = PermissionType.USER, action = PermissionAction.EDIT, scope = PermissionScope.MINE)
        account.hasPermission(permissionType = PermissionType.USER, action = PermissionAction.CREATE) -> null
        else -> account.validatePermission(tag = TAG, permissionType = PermissionType.USER, action = PermissionAction.EDIT)
    }

    /**
     * Saves the users that have no local row, or that are not older than it.
     *
     * @param users The users to save.
     */
    private suspend fun syncUsersInDatabase(users: List<User>) = mergePage(
        items = users,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> userDao.getUsersByUuids(userUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertUserInDatabase(user = it) }
    )

    /**
     * Inserts or updates a user in the local database.
     *
     * @param user The [User] domain model containing the details to save.
     * @return `true` if the user record was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertUserInDatabase(user: User): Boolean =
        userDao.upsertUser(User = user.toUserSchema()) > 0

    companion object {
        private const val TAG = "UserGateway"
    }
}
