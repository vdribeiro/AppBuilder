package com.app.builder.domain.gateway.buildingmaterial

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
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.buildingmaterial.BuildingMaterial
import com.app.builder.domain.gateway.account.filterMine
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validatePermission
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
 * Gateway implementation for Building Material Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for building material data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background building materials.
 */
class BuildingMaterialGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): BuildingMaterialUseCases, BuildingMaterialRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the building materials table. */
    private val buildingMaterialDao = database.buildingMaterialQueries

    /** Whether the account can read only the buildings linked to its user, and not every building: [PermissionAction.READ] is granted in [PermissionScope.MINE]. */
    private val readsOwnBuildings get() = account.permissions.scope(permissionType = PermissionType.BUILDING, action = PermissionAction.READ) == PermissionScope.MINE

    /** The unique identifiers of the buildings linked to the user of the account, or `null` when the account reads every building. */
    private val ownBuildingUuids: Flow<List<Uuid>>?
        get() = database.buildingUserQueries.getLinkedBuildingUuids(userUuid = account.userUuid).asFlow { it }.takeIf { readsOwnBuildings }

    override fun observeMaterialsInBuilding(buildingUuid: Uuid): Flow<List<MaterialInBuilding>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }

        return@flatMapPermissions buildingMaterialDao.getMaterialsInBuilding(buildingUuid = buildingUuid)
            .asFlow { it.toMaterialInBuilding() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_MATERIAL) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the materials in building $buildingUuid", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeBuildingsOfMaterial(materialUuid: Uuid): Flow<List<BuildingOfMaterial>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }

        return@flatMapPermissions buildingMaterialDao.getBuildingsOfMaterial(materialUuid = materialUuid)
            .asFlow { it.toBuildingOfMaterial() }
            .filterMine(mine = ownBuildingUuids, uuidOf = { it.building.uuid })
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_MATERIAL) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the buildings of material $materialUuid", throwable = it)
                emit(value = emptyList())
            }
    }

    override suspend fun upsertBuildingMaterial(buildingMaterial: BuildingMaterial) = withContext(context = Dispatcher.IO) {
        val buildingMine = database.buildingUserQueries.getLinkedBuilding(buildingUuid = buildingMaterial.buildingUuid, userUuid = account.userUuid).awaitAsList().isNotEmpty()
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.LINK, scope = if (buildingMine) PermissionScope.MINE else PermissionScope.ALL)?.let { return@withContext }
        account.validatePermission(tag = TAG, permissionType = PermissionType.MATERIAL, action = PermissionAction.READ)?.let { return@withContext }

        val link = database.safeTransaction {
            val storedCreatedAt = buildingMaterialDao.getBuildingMaterialsByUuids(buildingMaterialUuids = listOf(buildingMaterial.uuid)).awaitAsList().firstOrNull()?.createdAt
            buildingMaterial.copy(createdAt = storedCreatedAt ?: buildingMaterial.createdAt)
                .also { upsertBuildingMaterialInDatabase(buildingMaterial = it) }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert building material", throwable = it)
        }.getOrDefault(defaultValue = buildingMaterial)
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = link.uuid,
            entityType = EntityType.BUILDING_MATERIAL,
            type = Job.Type.POST,
            payload = encode(value = link)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncBuildingMaterials() = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_MATERIAL)
    }

    override suspend fun syncBuildingMaterial(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_MATERIAL, entityUuid = uuid)
    }

    override suspend fun executeSyncBuildingMaterials(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<BuildingMaterial>(
            tag = TAG,
            name = "building materials",
            job = job,
            database = database,
            url = URL.BuildingMaterials,
            lastSyncKey = if (readsOwnBuildings) SyncFile.Key.OWN_BUILDING_MATERIALS_LAST_SYNC_UTC else SyncFile.Key.BUILDING_MATERIALS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeIf { readsOwnBuildings },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncBuildingMaterialsInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.BUILDING_MATERIAL,
                    receivedUuids = receivedUuids,
                    getDeleted = { buildingMaterialDao.getDeletedBuildingMaterials().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { buildingMaterialDao.getBuildingMaterialUuids().awaitAsList() },
                    delete = { buildingMaterialDao.deleteBuildingMaterialsByUuids(buildingMaterialUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncBuildingMaterial(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<BuildingMaterial>(
            tag = TAG,
            name = "building material",
            job = job,
            database = database,
            url = URL.BuildingMaterials,
            save = { syncBuildingMaterialsInDatabase(buildingMaterials = listOf(it)) }
        )
    }

    override suspend fun executeUpsertBuildingMaterial(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.LINK, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<BuildingMaterial>(
            tag = TAG,
            name = "building material",
            job = job,
            database = database,
            url = URL.BuildingMaterials,
            save = { syncBuildingMaterialsInDatabase(buildingMaterials = listOf(it)) }
        )
    }

    /**
     * Saves the building materials that have no local row, or that are not older than it.
     *
     * @param buildingMaterials The building materials to save.
     */
    private suspend fun syncBuildingMaterialsInDatabase(buildingMaterials: List<BuildingMaterial>) = mergePage(
        items = buildingMaterials,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> buildingMaterialDao.getBuildingMaterialsByUuids(buildingMaterialUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertBuildingMaterialInDatabase(buildingMaterial = it) }
    )

    /**
     * Inserts or updates a building material in the local database.
     *
     * @param buildingMaterial The [BuildingMaterial] domain model containing the details to save.
     * @return `true` if the building material was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertBuildingMaterialInDatabase(buildingMaterial: BuildingMaterial): Boolean =
        buildingMaterialDao.upsertBuildingMaterial(BuildingMaterial = buildingMaterial.toBuildingMaterialSchema()) > 0

    companion object {
        private const val TAG = "BuildingMaterialGateway"
    }
}
