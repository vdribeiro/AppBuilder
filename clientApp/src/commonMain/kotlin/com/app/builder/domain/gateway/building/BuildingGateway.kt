package com.app.builder.domain.gateway.building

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
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.BuildingSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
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
import com.app.builder.domain.scheduler.deleteStaleRows
import com.app.builder.domain.scheduler.mergePage
import com.app.builder.domain.scheduler.syncCollection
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

        httpClient.syncCollection<Building>(
            tag = TAG,
            name = "buildings",
            job = job,
            database = database,
            url = URL.Buildings,
            lastSyncKey = AppFile.Sync.Key.BUILDINGS_LAST_SYNC_UTC,
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = { items ->
                mergePage(
                    items = items,
                    uuidOf = { it.uuid },
                    modifiedAtOf = { it.modifiedAt },
                    getLocal = { uuids -> buildingDao.getBuildingsByUuids(buildingUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
                    upsert = { upsertBuildingInDatabase(building = it) }
                )
            },
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.BUILDING,
                    receivedUuids = receivedUuids,
                    getDeleted = { buildingDao.getDeletedBuildings().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { buildingDao.getBuildingUuids().awaitAsList() },
                    delete = { buildingDao.deleteBuildingsByUuids(buildingUuids = it) }
                )
            }
        )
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
