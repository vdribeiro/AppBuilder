package com.app.builder.domain.gateway.building

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.BuildingSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.getPaginated
import com.app.builder.data.http.plugin.GoneException
import com.app.builder.data.http.post
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.Account
import com.app.builder.domain.Building
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.toHeaderMap
import database.AppDatabase

/**
 * Gateway implementation for Building Use Cases and Repository.
 *
 * @property account The account of the current user.
 * @property database The SQLite database instance for building data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background buildings.
 */
class BuildingGateway(
    private val account: Account,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): BuildingUseCases, BuildingRepository {

    /** Query interface for the buildings table. */
    private val buildingDao = database.buildingQueries

    override fun observeBuildings(): Flow<List<Building>> {
        account.validatePermission(tag = TAG, entityType = EntityType.BUILDING, permission = Permission.READ)?.let { return emptyFlow() }

        return buildingDao.getBuildings(mapper = ::BuildingSchema)
            .asFlow { it.toBuilding() }
            .onStart {
                val job = Job(
                    userUuid = account.userUuid,
                    entityType = EntityType.BUILDING,
                    type = Job.Type.GET,
                )
                scheduler.queue(job = job)
            }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe buildings", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeBuilding(uuid: Uuid): Flow<Building?> {
        account.validatePermission(tag = TAG, entityType = EntityType.BUILDING, permission = Permission.READ)?.let { return emptyFlow() }

        return buildingDao.getBuilding(buildingUuid = uuid)
            .asFlow { it.toBuilding() }
            .map { it.firstOrNull() }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe building", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun upsertBuilding(building: Building) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.BUILDING, permission = Permission.WRITE)?.let { return@withContext }

        database.safeTransaction {
            upsertBuildingInDatabase(building = building)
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
        account.validatePermission(tag = TAG, entityType = EntityType.BUILDING, permission = Permission.READ)?.let { return@withContext }

        val job = Job(
            userUuid = account.userUuid,
            entityType = EntityType.BUILDING,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncBuilding(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.BUILDING, permission = Permission.READ)?.let { return@withContext }

        val job = Job(
            userUuid = account.userUuid,
            entityUuid = uuid,
            entityType = EntityType.BUILDING,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun executeSyncBuildings(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.BUILDING, permission = Permission.READ)?.let { return@withContext it.toJobResult() }

        var latestReceivedAt: Instant? = null
        val sync = AppFile.Sync.cache().value.orEmpty()
        val lastSync = sync[AppFile.Sync.Key.BUILDINGS_LAST_SYNC_UTC]
        val receivedUuids = mutableSetOf<Uuid>()

        suspend fun fetchBuildings(lastSync: String?): HttpResult<Unit> = httpClient.getPaginated<Building>(
            request = HttpRequest(
                url = URL.Buildings,
                headerMap = job.toHeaderMap(),
                queryMap = buildMap { if (!lastSync.isNullOrBlank()) put(key = Query.LastSyncUtc, value = lastSync) }
            ),
            pageSize = ServerConfigs.value.pageSize,
            cursorOf = { it.receivedAt.toString() to it.uuid.toString() }
        ) { buildings ->
            latestReceivedAt = AppFile.Sync.latestReceivedAt(latest = latestReceivedAt, items = buildings) { it.receivedAt }
            receivedUuids += buildings.map { it.uuid }
            database.safeTransaction {
                syncBuildingsInDatabase(buildings = buildings)
            }.fold(onSuccess = { HttpResult.Success(data = Unit) }, onFailure = { HttpResult.Error(error = it) })
        }

        val deltaResult = fetchBuildings(lastSync = lastSync)
        val fullSync = (deltaResult as? HttpResult.Error)?.error is GoneException
        if (fullSync) Telemetry.info(tag = TAG, message = "Watermark older than the tombstone retention, running a full sync of buildings")
        val result = if (fullSync) fetchBuildings(lastSync = null) else deltaResult

        when (result) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to sync buildings", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction { deleteStaleBuildingsFromDatabase(receivedUuids = receivedUuids.takeIf { fullSync }) }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to delete stale buildings", throwable = it)
                    return@withContext it.toJobResult()
                }
                AppFile.Sync.saveWatermark(key = AppFile.Sync.Key.BUILDINGS_LAST_SYNC_UTC, latestReceivedAt = latestReceivedAt)
                Telemetry.info(tag = TAG, message = "Successfully fetched buildings")
                JobResult.Success
            }
        }
    }

    override suspend fun executeSyncBuilding(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.BUILDING, permission = Permission.READ)?.let { return@withContext it.toJobResult() }

        val entityUuid = job.entityUuid ?: return@withContext Throwable(message = "Missing entity uuid").toJobResult()

        when (val result = httpClient.get<Building>(
            request = HttpRequest(
                url = URL.Buildings,
                headerMap = job.toHeaderMap()
            ),
            uuid = entityUuid
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get remote building $entityUuid", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction {
                    syncBuildingInDatabase(building = result.data)
                }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to sync building $entityUuid", throwable = it)
                    return@withContext it.toJobResult()
                }
                Telemetry.info(tag = TAG, message = "Successfully fetched building $entityUuid")
                JobResult.Success
            }
        }
    }

    override suspend fun executeUpsertBuilding(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.BUILDING, permission = Permission.WRITE)?.let { return@withContext it.toJobResult() }

        val building = job.payload?.let { decode<Building>(value = it) } ?: run {
            val throwable = Throwable(message = "Unable to decode building")
            Telemetry.error(tag = TAG, message = "Invalid building payload", throwable = throwable)
            return@withContext throwable.toJobResult()
        }

        when (val result = httpClient.post<Building, Building>(
            request = HttpRequest(
                url = URL.Buildings,
                headerMap = job.toHeaderMap(),
            ),
            body = building
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to post building", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction {
                    syncBuildingInDatabase(building = result.data)
                }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to sync building", throwable = it)
                    return@withContext it.toJobResult()
                }
                Telemetry.info(tag = TAG, message = "Successfully upserted building")
                JobResult.Success
            }
        }
    }

    /**
     * Synchronizes a single remote building with the local database.
     * This function performs a conflict-aware update by fetching the local equivalent of the building and comparing their `modifiedAt` timestamps.
     * The building is only saved to the database if it does not exist locally, or if the remote version is not older than the local one.
     *
     * @param building The remote [Building] domain model to evaluate and potentially save.
     */
    private suspend fun syncBuildingInDatabase(building: Building) {
        val localBuilding = buildingDao.getBuilding(buildingUuid = building.uuid).awaitAsOneOrNull()
        if (localBuilding == null || building.modifiedAt >= localBuilding.modifiedAt) upsertBuildingInDatabase(building = building)
    }

    /**
     * Synchronizes a batch of remote buildings with the local database.
     * This function performs an optimized, conflict-aware synchronization.
     * It first queries the local database in chunks to find existing buildings.
     * It then compares the `modifiedAt` timestamps in memory, keeping any remote building that is not older than its local counterpart.
     * Finally, it upserts the outdated buildings.
     *
     * @param buildings The list of remote [Building] objects to synchronize locally.
     */
    private suspend fun syncBuildingsInDatabase(buildings: List<Building>) {
        val localBuildingsMap = getBuildingsByUuidsFromDatabase(uuids = buildings.map { it.uuid }).associateBy { it.uuid }
        buildings.forEach { building ->
            val localBuilding = localBuildingsMap[building.uuid]
            if (localBuilding == null || building.modifiedAt >= localBuilding.modifiedAt) upsertBuildingInDatabase(building = building)
        }
    }

    /**
     * Retrieves buildings matching the given UUIDs from the local database, in chunks.
     * SQLite limits the number of bound parameters allowed in a single statement, so large lists are split into batches before querying.
     *
     * @param uuids The building UUIDs to look up.
     * @return The matching [BuildingSchema] entities, merged across all chunks.
     */
    private suspend fun getBuildingsByUuidsFromDatabase(uuids: List<Uuid>): List<BuildingSchema> = buildList {
        uuids.chunked(size = ClientConfigs.value.batchSize).forEach { uuidChunk ->
            addAll(elements = buildingDao.getBuildingsByUuids(buildingUuids = uuidChunk).awaitAsList())
        }
    }

    /**
     * Inserts or updates a building in the local database.
     *
     * @param building The [Building] domain model containing the details to save.
     * @return `true` if the building was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertBuildingInDatabase(building: Building): Boolean =
        buildingDao.upsertBuilding(Building = building.toBuildingSchema()) > 0

    /**
     * Deletes the local buildings deleted longer than [ServerConfigs.tombstoneRetention] ago and, after a full sync, the buildings it didn't receive.
     * The buildings with a pending or running job are kept.
     *
     * @param receivedUuids The uuids of the buildings a full sync received, or `null` after a delta sync.
     */
    private suspend fun deleteStaleBuildingsFromDatabase(receivedUuids: Set<Uuid>?) {
        val before = now() - ServerConfigs.value.tombstoneRetention.milliseconds
        val purged = buildingDao.getDeletedBuildings().awaitAsList().filter { it.deletedAt < before }.map { it.uuid }
        val unreceived = receivedUuids?.let { received -> buildingDao.getBuildingUuids().awaitAsList().filterNot { it in received } }.orEmpty()
        val active = scheduler.getActiveEntityUuids(entityType = EntityType.BUILDING)
        ((purged + unreceived).toSet() - active).chunked(size = ClientConfigs.value.batchSize).forEach { buildingDao.deleteBuildingsByUuids(buildingUuids = it) }
    }

    companion object {
        private const val TAG = "BuildingGateway"
    }
}
