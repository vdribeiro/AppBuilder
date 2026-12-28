package com.app.builder.domain.gateway.equipment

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
import com.app.builder.data.database.EquipmentSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validateAnyPermission
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.gateway.account.validateWrite
import com.app.builder.domain.gateway.equipmentuser.toEquipmentUserSchema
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
import database.AppDatabase

/**
 * Gateway implementation for Equipment Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for equipment data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background equipments.
 */
class EquipmentGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): EquipmentUseCases, EquipmentRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the equipments table. */
    private val equipmentDao = database.equipmentQueries

    /** Query interface for the equipment users table, used to find the equipments linked to the user of the account. */
    private val equipmentUserDao = database.equipmentUserQueries

    /** Whether the account can read only the equipments linked to its user, and not every equipment: [PermissionAction.READ] is granted in [PermissionScope.MINE]. */
    private val readsOwnEquipments get() = account.permissions.scope(permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ) == PermissionScope.MINE

    override fun observeEquipments(): Flow<List<Equipment>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }
        val query = when {
            readsOwnEquipments -> equipmentUserDao.getLinkedEquipments(userUuid = account.userUuid, mapper = ::EquipmentSchema)
            else -> equipmentDao.getEquipments(mapper = ::EquipmentSchema)
        }

        return@flatMapPermissions query
            .asFlow { it.toEquipment() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.EQUIPMENT) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe equipments", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeEquipment(uuid: Uuid): Flow<Equipment?> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = null) }
        val query = when {
            readsOwnEquipments -> equipmentUserDao.getLinkedEquipment(equipmentUuid = uuid, userUuid = account.userUuid, mapper = ::EquipmentSchema)
            else -> equipmentDao.getEquipment(equipmentUuid = uuid, mapper = ::EquipmentSchema)
        }

        return@flatMapPermissions query
            .asFlow { it.toEquipment() }
            .map { it.firstOrNull() }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe equipment", throwable = it)
                emit(value = null)
            }
    }

    override fun observeEquipmentMine(uuid: Uuid): Flow<Boolean> = equipmentUserDao.getLinkedEquipmentUuids(userUuid = account.userUuid)
        .asFlow { it }
        .map { uuid in it }
        .flowOn(context = Dispatcher.IO)
        .catch {
            Telemetry.error(tag = TAG, message = "Unable to observe if equipment $uuid is linked to the user", throwable = it)
            emit(value = false)
        }

    override suspend fun upsertEquipment(equipment: Equipment) = withContext(context = Dispatcher.IO) {
        val stored = equipmentDao.getEquipmentsByUuids(equipmentUuids = listOf(equipment.uuid)).awaitAsList().firstOrNull()
        val link = EquipmentUser(equipmentUuid = equipment.uuid, userUuid = account.userUuid)
        val mine = equipmentUserDao.getEquipmentUsersByUuids(equipmentUserUuids = listOf(link.uuid)).awaitAsList().any { it.deletedAt == null }
        account.validateWrite(tag = TAG, permissionType = PermissionType.EQUIPMENT, stored = stored != null, deleted = equipment.deletedAt != null, storedDeleted = stored?.deletedAt != null, mine = mine)?.let { return@withContext }

        database.safeTransaction {
            upsertEquipmentInDatabase(equipment = equipment)
            // A new equipment is linked to the user that creates it when that user only reads its own equipments, as the server does
            if (stored == null && readsOwnEquipments) equipmentUserDao.upsertEquipmentUser(EquipmentUser = link.toEquipmentUserSchema())
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert equipment", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = equipment.uuid,
            entityType = EntityType.EQUIPMENT,
            type = Job.Type.POST,
            payload = encode(value = equipment)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncEquipments() = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.EQUIPMENT)
    }

    override suspend fun syncEquipment(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.EQUIPMENT, entityUuid = uuid)
    }

    override suspend fun executeSyncEquipments(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<Equipment>(
            tag = TAG,
            name = "equipments",
            job = job,
            database = database,
            url = URL.Equipments,
            lastSyncKey = if (readsOwnEquipments) SyncFile.Key.OWN_EQUIPMENTS_LAST_SYNC_UTC else SyncFile.Key.EQUIPMENTS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeIf { readsOwnEquipments },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncEquipmentsInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.EQUIPMENT,
                    receivedUuids = receivedUuids,
                    getDeleted = { equipmentDao.getDeletedEquipments().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = {
                        when {
                            readsOwnEquipments -> equipmentUserDao.getLinkedEquipmentUuids(userUuid = account.userUuid).awaitAsList()
                            else -> equipmentDao.getEquipmentUuids().awaitAsList()
                        }
                    },
                    delete = { equipmentDao.deleteEquipmentsByUuids(equipmentUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncEquipment(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<Equipment>(
            tag = TAG,
            name = "equipment",
            job = job,
            database = database,
            url = URL.Equipments,
            save = { syncEquipmentsInDatabase(equipments = listOf(it)) }
        )
    }

    override suspend fun executeUpsertEquipment(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validateAnyPermission(tag = TAG, permissionType = PermissionType.EQUIPMENT)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<Equipment>(
            tag = TAG,
            name = "equipment",
            job = job,
            database = database,
            url = URL.Equipments,
            save = { syncEquipmentsInDatabase(equipments = listOf(it)) }
        )
    }

    /**
     * Saves the equipments that have no local row, or that are not older than it.
     *
     * @param equipments The equipments to save.
     */
    private suspend fun syncEquipmentsInDatabase(equipments: List<Equipment>) = mergePage(
        items = equipments,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> equipmentDao.getEquipmentsByUuids(equipmentUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertEquipmentInDatabase(equipment = it) }
    )

    /**
     * Inserts or updates an equipment in the local database.
     *
     * @param equipment The [Equipment] domain model containing the details to save.
     * @return `true` if the equipment was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertEquipmentInDatabase(equipment: Equipment): Boolean =
        equipmentDao.upsertEquipment(Equipment = equipment.toEquipmentSchema()) > 0

    companion object {
        private const val TAG = "EquipmentGateway"
    }
}
