package com.app.builder.domain.gateway.building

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
import com.app.builder.data.database.BuildingSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validateAnyPermission
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.gateway.account.validateWrite
import com.app.builder.domain.gateway.buildinguser.toBuildingUserSchema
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
 * Gateway implementation for Building Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for building data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background buildings.
 */
class BuildingGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): BuildingUseCases, BuildingRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the buildings table. */
    private val buildingDao = database.buildingQueries

    /** Query interface for the building users table, used to find the buildings linked to the user of the account. */
    private val buildingUserDao = database.buildingUserQueries

    /** Whether the account can read only the buildings linked to its user, and not every building: [PermissionAction.READ] is granted in [PermissionScope.MINE]. */
    private val readsOwnBuildings get() = account.permissions.scope(permissionType = PermissionType.BUILDING, action = PermissionAction.READ) == PermissionScope.MINE

    override fun observeBuildings(): Flow<List<Building>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }
        val query = when {
            readsOwnBuildings -> buildingUserDao.getLinkedBuildings(userUuid = account.userUuid, mapper = ::BuildingSchema)
            else -> buildingDao.getBuildings(mapper = ::BuildingSchema)
        }

        return@flatMapPermissions query
            .asFlow { it.toBuilding() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe buildings", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeBuilding(uuid: Uuid): Flow<Building?> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = null) }
        val query = when {
            readsOwnBuildings -> buildingUserDao.getLinkedBuilding(buildingUuid = uuid, userUuid = account.userUuid, mapper = ::BuildingSchema)
            else -> buildingDao.getBuilding(buildingUuid = uuid, mapper = ::BuildingSchema)
        }

        return@flatMapPermissions query
            .asFlow { it.toBuilding() }
            .map { it.firstOrNull() }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe building", throwable = it)
                emit(value = null)
            }
    }

    override fun observeLinkableBuildings(): Flow<List<Building>> = currentAccount.flatMapPermissions {
        when (account.permissions.scope(permissionType = PermissionType.BUILDING, action = PermissionAction.LINK)) {
            PermissionScope.ALL -> observeBuildings()
            PermissionScope.MINE -> buildingUserDao.getLinkedBuildings(userUuid = account.userUuid, mapper = ::BuildingSchema)
                .asFlow { it.toBuilding() }
                .flowOn(context = Dispatcher.IO)
                .catch {
                    Telemetry.error(tag = TAG, message = "Unable to observe the buildings linked to the user", throwable = it)
                    emit(value = emptyList())
                }

            null -> flowOf(value = emptyList())
        }
    }

    override fun observeBuildingMine(uuid: Uuid): Flow<Boolean> = buildingUserDao.getLinkedBuildingUuids(userUuid = account.userUuid)
        .asFlow { it }
        .map { uuid in it }
        .flowOn(context = Dispatcher.IO)
        .catch {
            Telemetry.error(tag = TAG, message = "Unable to observe if building $uuid is linked to the user", throwable = it)
            emit(value = false)
        }

    override suspend fun upsertBuilding(building: Building) = withContext(context = Dispatcher.IO) {
        val stored = buildingDao.getBuildingsByUuids(buildingUuids = listOf(building.uuid)).awaitAsList().firstOrNull()
        val link = BuildingUser(buildingUuid = building.uuid, userUuid = account.userUuid)
        val mine = buildingUserDao.getBuildingUsersByUuids(buildingUserUuids = listOf(link.uuid)).awaitAsList().any { it.deletedAt == null }
        account.validateWrite(tag = TAG, permissionType = PermissionType.BUILDING, stored = stored != null, deleted = building.deletedAt != null, storedDeleted = stored?.deletedAt != null, mine = mine)?.let { return@withContext }

        database.safeTransaction {
            upsertBuildingInDatabase(building = building)
            // A new building is linked to the user that creates it when that user only reads its own buildings, as the server does
            if (stored == null && readsOwnBuildings) buildingUserDao.upsertBuildingUser(BuildingUser = link.toBuildingUserSchema())
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert building", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = building.uuid,
            entityType = EntityType.BUILDING,
            type = Job.Type.POST,
            payload = encode(value = building)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncBuildings() = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING)
    }

    override suspend fun syncBuilding(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING, entityUuid = uuid)
    }

    override suspend fun executeSyncBuildings(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<Building>(
            tag = TAG,
            name = "buildings",
            job = job,
            database = database,
            url = URL.Buildings,
            lastSyncKey = if (readsOwnBuildings) SyncFile.Key.OWN_BUILDINGS_LAST_SYNC_UTC else SyncFile.Key.BUILDINGS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeIf { readsOwnBuildings },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncBuildingsInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.BUILDING,
                    receivedUuids = receivedUuids,
                    getDeleted = { buildingDao.getDeletedBuildings().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = {
                        when {
                            readsOwnBuildings -> buildingUserDao.getLinkedBuildingUuids(userUuid = account.userUuid).awaitAsList()
                            else -> buildingDao.getBuildingUuids().awaitAsList()
                        }
                    },
                    delete = { buildingDao.deleteBuildingsByUuids(buildingUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncBuilding(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<Building>(
            tag = TAG,
            name = "building",
            job = job,
            database = database,
            url = URL.Buildings,
            save = { syncBuildingsInDatabase(buildings = listOf(it)) }
        )
    }

    override suspend fun executeUpsertBuilding(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validateAnyPermission(tag = TAG, permissionType = PermissionType.BUILDING)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<Building>(
            tag = TAG,
            name = "building",
            job = job,
            database = database,
            url = URL.Buildings,
            save = { syncBuildingsInDatabase(buildings = listOf(it)) }
        )
    }

    /**
     * Saves the buildings that have no local row, or that are not older than it.
     *
     * @param buildings The buildings to save.
     */
    private suspend fun syncBuildingsInDatabase(buildings: List<Building>) = mergePage(
        items = buildings,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> buildingDao.getBuildingsByUuids(buildingUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertBuildingInDatabase(building = it) }
    )

    /**
     * Inserts or updates a building in the local database.
     *
     * @param building The [Building] domain model containing the details to save.
     * @return `true` if the building was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertBuildingInDatabase(building: Building): Boolean =
        buildingDao.upsertBuilding(Building = building.toBuildingSchema()) > 0

    companion object {
        private const val TAG = "BuildingGateway"
    }
}
