package com.app.builder.domain.gateway.equipmentuser

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.EquipmentSchema
import com.app.builder.data.database.UserSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.gateway.account.filterMine
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.gateway.authentication.toUser
import com.app.builder.domain.gateway.equipment.toEquipment
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.scope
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
 * Gateway implementation for Equipment User Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for equipment user data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background equipment users.
 */
class EquipmentUserGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): EquipmentUserUseCases, EquipmentUserRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the equipment users table. */
    private val equipmentUserDao = database.equipmentUserQueries

    /** Whether the account can read only the equipments linked to its user, and not every equipment: [PermissionAction.READ] is granted in [PermissionScope.MINE]. */
    private val readsOwnEquipments get() = account.permissions.scope(permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ) == PermissionScope.MINE

    /** The unique identifiers of the equipments linked to the user of the account, or `null` when the account reads every equipment. */
    private val ownEquipmentUuids: Flow<List<Uuid>>?
        get() = database.equipmentUserQueries.getLinkedEquipmentUuids(userUuid = account.userUuid).asFlow { it }.takeIf { readsOwnEquipments }

    override fun observeUsersOfEquipment(equipmentUuid: Uuid): Flow<List<User>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }

        return@flatMapPermissions equipmentUserDao.getUsersOfEquipment(equipmentUuid = equipmentUuid, mapper = ::UserSchema)
            .asFlow { it.toUser() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.EQUIPMENT_USER) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the users of equipment $equipmentUuid", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeEquipmentsOfUser(userUuid: Uuid): Flow<List<Equipment>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }

        return@flatMapPermissions equipmentUserDao.getEquipmentsOfUser(userUuid = userUuid, mapper = ::EquipmentSchema)
            .asFlow { it.toEquipment() }
            .filterMine(mine = ownEquipmentUuids, uuidOf = { it.uuid })
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.EQUIPMENT_USER) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the equipments of user $userUuid", throwable = it)
                emit(value = emptyList())
            }
    }

    override suspend fun upsertEquipmentUser(equipmentUser: EquipmentUser) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.LINK_USER)?.let { return@withContext }

        val link = database.safeTransaction {
            val storedCreatedAt = equipmentUserDao.getEquipmentUsersByUuids(equipmentUserUuids = listOf(equipmentUser.uuid)).awaitAsList().firstOrNull()?.createdAt
            equipmentUser.copy(createdAt = storedCreatedAt ?: equipmentUser.createdAt)
                .also { upsertEquipmentUserInDatabase(equipmentUser = it) }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert equipment user", throwable = it)
        }.getOrDefault(defaultValue = equipmentUser)
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = link.uuid,
            entityType = EntityType.EQUIPMENT_USER,
            type = Job.Type.POST,
            payload = encode(value = link)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncEquipmentUsers() = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.EQUIPMENT_USER)
    }

    override suspend fun syncEquipmentUser(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.EQUIPMENT_USER, entityUuid = uuid)
    }

    override suspend fun executeSyncEquipmentUsers(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<EquipmentUser>(
            tag = TAG,
            name = "equipment users",
            job = job,
            database = database,
            url = URL.EquipmentUsers,
            lastSyncKey = if (readsOwnEquipments) SyncFile.Key.OWN_EQUIPMENT_USERS_LAST_SYNC_UTC else SyncFile.Key.EQUIPMENT_USERS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeIf { readsOwnEquipments },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncEquipmentUsersInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.EQUIPMENT_USER,
                    receivedUuids = receivedUuids,
                    getDeleted = { equipmentUserDao.getDeletedEquipmentUsers().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { equipmentUserDao.getEquipmentUserUuids().awaitAsList() },
                    delete = { equipmentUserDao.deleteEquipmentUsersByUuids(equipmentUserUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncEquipmentUser(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<EquipmentUser>(
            tag = TAG,
            name = "equipment user",
            job = job,
            database = database,
            url = URL.EquipmentUsers,
            save = { syncEquipmentUsersInDatabase(equipmentUsers = listOf(it)) }
        )
    }

    override suspend fun executeUpsertEquipmentUser(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.LINK_USER)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<EquipmentUser>(
            tag = TAG,
            name = "equipment user",
            job = job,
            database = database,
            url = URL.EquipmentUsers,
            save = { syncEquipmentUsersInDatabase(equipmentUsers = listOf(it)) }
        )
    }

    /**
     * Saves the equipment users that have no local row, or that are not older than it.
     *
     * @param equipmentUsers The equipment users to save.
     */
    private suspend fun syncEquipmentUsersInDatabase(equipmentUsers: List<EquipmentUser>) = mergePage(
        items = equipmentUsers,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> equipmentUserDao.getEquipmentUsersByUuids(equipmentUserUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertEquipmentUserInDatabase(equipmentUser = it) }
    )

    /**
     * Inserts or updates an equipment user in the local database.
     *
     * @param equipmentUser The [EquipmentUser] domain model containing the details to save.
     * @return `true` if the equipment user was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertEquipmentUserInDatabase(equipmentUser: EquipmentUser): Boolean =
        equipmentUserDao.upsertEquipmentUser(EquipmentUser = equipmentUser.toEquipmentUserSchema()) > 0

    companion object {
        private const val TAG = "EquipmentUserGateway"
    }
}
