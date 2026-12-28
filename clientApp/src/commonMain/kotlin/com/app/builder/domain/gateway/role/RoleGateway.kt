package com.app.builder.domain.gateway.role

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.RoleSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.role.Role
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
import database.AppDatabase

/**
 * Gateway implementation for Role Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for role data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background roles.
 */
class RoleGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): RoleUseCases, RoleRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the roles table. */
    private val roleDao = database.roleQueries

    override fun observeRoles(): Flow<List<Role>> = roleDao.getRoles(mapper = ::RoleSchema)
        .asFlow { it.toRole() }
        .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.ROLE) }
        .flowOn(context = Dispatcher.IO)
        .catch {
            Telemetry.error(tag = TAG, message = "Unable to observe roles", throwable = it)
            emit(value = emptyList())
        }

    override fun observeRole(uuid: Uuid): Flow<Role?> = roleDao.getRole(roleUuid = uuid)
        .asFlow { it.toRole() }
        .map { it.firstOrNull() }
        .flowOn(context = Dispatcher.IO)
        .catch {
            Telemetry.error(tag = TAG, message = "Unable to observe role", throwable = it)
            emit(value = null)
        }

    override suspend fun upsertRole(role: Role) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)?.let { return@withContext }
        database.safeTransaction {
            upsertRoleInDatabase(role = role)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert role", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = role.uuid,
            entityType = EntityType.ROLE,
            type = Job.Type.POST,
            payload = encode(value = role)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncRoles() = withContext(context = Dispatcher.IO) {
        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.ROLE)
    }

    override suspend fun syncRole(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.ROLE, entityUuid = uuid)
    }

    override suspend fun executeSyncRoles(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.syncCollection<Role>(
            tag = TAG,
            name = "roles",
            job = job,
            database = database,
            url = URL.Roles,
            lastSyncKey = SyncFile.Key.ROLES_LAST_SYNC_UTC,
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncRolesInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.ROLE,
                    receivedUuids = receivedUuids,
                    getDeleted = { roleDao.getDeletedRoles().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { roleDao.getRoleUuids().awaitAsList() },
                    delete = { roleDao.deleteRolesByUuids(roleUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncRole(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.syncItem<Role>(
            tag = TAG,
            name = "role",
            job = job,
            database = database,
            url = URL.Roles,
            save = { syncRolesInDatabase(roles = listOf(it)) }
        )
    }

    override suspend fun executeUpsertRole(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<Role>(
            tag = TAG,
            name = "role",
            job = job,
            database = database,
            url = URL.Roles,
            save = { syncRolesInDatabase(roles = listOf(it)) }
        )
    }

    /**
     * Saves the roles that have no local row, or that are not older than it.
     *
     * @param roles The roles to save.
     */
    private suspend fun syncRolesInDatabase(roles: List<Role>) = mergePage(
        items = roles,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> roleDao.getRolesByUuids(roleUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertRoleInDatabase(role = it) }
    )

    /**
     * Inserts or updates a role in the local database.
     *
     * @param role The [Role] domain model containing the details to save.
     * @return `true` if the role was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertRoleInDatabase(role: Role): Boolean =
        roleDao.upsertRole(Role = role.toRoleSchema()) > 0

    companion object {
        private const val TAG = "RoleGateway"
    }
}
