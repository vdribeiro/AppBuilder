package com.app.builder.domain.gateway.buildingequipment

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
import com.app.builder.data.database.BuildingSchema
import com.app.builder.data.database.EquipmentSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildingequipment.BuildingEquipment
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.gateway.account.filterMine
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.gateway.building.toBuilding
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
import database.AppDatabase

/**
 * Gateway implementation for Building Equipment Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for building equipment data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background building equipments.
 */
class BuildingEquipmentGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): BuildingEquipmentUseCases, BuildingEquipmentRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the building equipments table. */
    private val buildingEquipmentDao = database.buildingEquipmentQueries

    /** Whether the account can read only the buildings linked to its user, and not every building: [PermissionAction.READ] is granted in [PermissionScope.MINE]. */
    private val readsOwnBuildings get() = account.permissions.scope(permissionType = PermissionType.BUILDING, action = PermissionAction.READ) == PermissionScope.MINE

    /** Whether the account can read only the equipments linked to its user, and not every equipment: [PermissionAction.READ] is granted in [PermissionScope.MINE]. */
    private val readsOwnEquipments get() = account.permissions.scope(permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ) == PermissionScope.MINE

    /** The unique identifiers of the buildings linked to the user of the account, or `null` when the account reads every building. */
    private val ownBuildingUuids: Flow<List<Uuid>>?
        get() = database.buildingUserQueries.getLinkedBuildingUuids(userUuid = account.userUuid).asFlow { it }.takeIf { readsOwnBuildings }

    /** The unique identifiers of the equipments linked to the user of the account, or `null` when the account reads every equipment. */
    private val ownEquipmentUuids: Flow<List<Uuid>>?
        get() = database.equipmentUserQueries.getLinkedEquipmentUuids(userUuid = account.userUuid).asFlow { it }.takeIf { readsOwnEquipments }

    override fun observeEquipmentsInBuilding(buildingUuid: Uuid): Flow<List<Equipment>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }

        return@flatMapPermissions buildingEquipmentDao.getEquipmentsInBuilding(buildingUuid = buildingUuid, mapper = ::EquipmentSchema)
            .asFlow { it.toEquipment() }
            .filterMine(mine = ownEquipmentUuids, uuidOf = { it.uuid })
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_EQUIPMENT) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the equipments in building $buildingUuid", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeBuildingsOfEquipment(equipmentUuid: Uuid): Flow<List<Building>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }

        return@flatMapPermissions buildingEquipmentDao.getBuildingsOfEquipment(equipmentUuid = equipmentUuid, mapper = ::BuildingSchema)
            .asFlow { it.toBuilding() }
            .filterMine(mine = ownBuildingUuids, uuidOf = { it.uuid })
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_EQUIPMENT) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the buildings of equipment $equipmentUuid", throwable = it)
                emit(value = emptyList())
            }
    }

    override suspend fun upsertBuildingEquipment(buildingEquipment: BuildingEquipment) = withContext(context = Dispatcher.IO) {
        val userUuid = account.userUuid
        val buildingMine = database.buildingUserQueries.getLinkedBuilding(buildingUuid = buildingEquipment.buildingUuid, userUuid = userUuid).awaitAsList().isNotEmpty()
        val equipmentMine = database.equipmentUserQueries.getLinkedEquipment(equipmentUuid = buildingEquipment.equipmentUuid, userUuid = userUuid).awaitAsList().isNotEmpty()
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.LINK, scope = if (buildingMine) PermissionScope.MINE else PermissionScope.ALL)?.let { return@withContext }
        account.validatePermission(tag = TAG, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ, scope = if (equipmentMine) PermissionScope.MINE else PermissionScope.ALL)?.let { return@withContext }

        val link = database.safeTransaction {
            val storedCreatedAt = buildingEquipmentDao.getBuildingEquipmentsByUuids(buildingEquipmentUuids = listOf(buildingEquipment.uuid)).awaitAsList().firstOrNull()?.createdAt
            buildingEquipment.copy(createdAt = storedCreatedAt ?: buildingEquipment.createdAt)
                .also { upsertBuildingEquipmentInDatabase(buildingEquipment = it) }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert building equipment", throwable = it)
        }.getOrDefault(defaultValue = buildingEquipment)
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = link.uuid,
            entityType = EntityType.BUILDING_EQUIPMENT,
            type = Job.Type.POST,
            payload = encode(value = link)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncBuildingEquipments() = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_EQUIPMENT)
    }

    override suspend fun syncBuildingEquipment(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_EQUIPMENT, entityUuid = uuid)
    }

    override suspend fun executeSyncBuildingEquipments(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<BuildingEquipment>(
            tag = TAG,
            name = "building equipments",
            job = job,
            database = database,
            url = URL.BuildingEquipments,
            lastSyncKey = if (readsOwnBuildings) SyncFile.Key.OWN_BUILDING_EQUIPMENTS_LAST_SYNC_UTC else SyncFile.Key.BUILDING_EQUIPMENTS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeIf { readsOwnBuildings },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncBuildingEquipmentsInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.BUILDING_EQUIPMENT,
                    receivedUuids = receivedUuids,
                    getDeleted = { buildingEquipmentDao.getDeletedBuildingEquipments().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { buildingEquipmentDao.getBuildingEquipmentUuids().awaitAsList() },
                    delete = { buildingEquipmentDao.deleteBuildingEquipmentsByUuids(buildingEquipmentUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncBuildingEquipment(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<BuildingEquipment>(
            tag = TAG,
            name = "building equipment",
            job = job,
            database = database,
            url = URL.BuildingEquipments,
            save = { syncBuildingEquipmentsInDatabase(buildingEquipments = listOf(it)) }
        )
    }

    override suspend fun executeUpsertBuildingEquipment(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.LINK, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<BuildingEquipment>(
            tag = TAG,
            name = "building equipment",
            job = job,
            database = database,
            url = URL.BuildingEquipments,
            save = { syncBuildingEquipmentsInDatabase(buildingEquipments = listOf(it)) }
        )
    }

    /**
     * Saves the building equipments that have no local row, or that are not older than it.
     *
     * @param buildingEquipments The building equipments to save.
     */
    private suspend fun syncBuildingEquipmentsInDatabase(buildingEquipments: List<BuildingEquipment>) = mergePage(
        items = buildingEquipments,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> buildingEquipmentDao.getBuildingEquipmentsByUuids(buildingEquipmentUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertBuildingEquipmentInDatabase(buildingEquipment = it) }
    )

    /**
     * Inserts or updates a building equipment in the local database.
     *
     * @param buildingEquipment The [BuildingEquipment] domain model containing the details to save.
     * @return `true` if the building equipment was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertBuildingEquipmentInDatabase(buildingEquipment: BuildingEquipment): Boolean =
        buildingEquipmentDao.upsertBuildingEquipment(BuildingEquipment = buildingEquipment.toBuildingEquipmentSchema()) > 0

    companion object {
        private const val TAG = "BuildingEquipmentGateway"
    }
}
