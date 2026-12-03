package com.app.builder.domain.gateway.devicelocation

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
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
import com.app.builder.data.database.DeviceLocationSchema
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
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.DeviceLocation
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.toHeaderMap
import database.AppDatabase

/**
 * Gateway implementation for DeviceLocation Use Cases and Repository.
 * An account reads the device locations of every user with the [Permission.READ] permission and its own without it.
 * It writes any device location with the [Permission.WRITE] permission and only creates its own without it.
 *
 * @property account The account of the current user.
 * @property database The SQLite database instance for device location data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class DeviceLocationGateway(
    private val account: Account,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): DeviceLocationUseCases, DeviceLocationRepository {

    /** Query interface for the device locations table. */
    private val deviceLocationDao = database.deviceLocationQueries

    override fun observeDeviceLocations(): Flow<List<DeviceLocation>> {
        val query = when {
            account.hasPermission(entityType = EntityType.DEVICE_LOCATION, permission = Permission.READ) -> deviceLocationDao.getDeviceLocations(mapper = ::DeviceLocationSchema)
            else -> deviceLocationDao.getDeviceLocationsOfUser(userUuid = account.userUuid, mapper = ::DeviceLocationSchema)
        }

        return query
            .asFlow { it.toDeviceLocation() }
            .onStart {
                val job = Job(
                    userUuid = account.userUuid,
                    entityType = EntityType.DEVICE_LOCATION,
                    type = Job.Type.GET,
                )
                scheduler.queue(job = job)
            }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe device locations", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeDeviceLocation(uuid: Uuid): Flow<DeviceLocation?> =
        deviceLocationDao.getDeviceLocation(deviceLocationUuid = uuid)
            .asFlow { it.toDeviceLocation() }
            .map { deviceLocations -> deviceLocations.firstOrNull()?.takeIf { account.hasPermission(entityType = EntityType.DEVICE_LOCATION, permission = Permission.READ) || it.userUuid == account.userUuid } }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe device location", throwable = it)
                emit(value = null)
            }

    override suspend fun upsertDeviceLocation(deviceLocation: DeviceLocation) = withContext(context = Dispatcher.IO) {
        val created = deviceLocation.userUuid == account.userUuid && deviceLocation.deletedAt == null && deviceLocationDao.getDeviceLocation(deviceLocationUuid = deviceLocation.uuid).awaitAsOneOrNull() == null
        if (!created) account.validatePermission(tag = TAG, entityType = EntityType.DEVICE_LOCATION, permission = Permission.WRITE)?.let { return@withContext }

        database.safeTransaction {
            upsertDeviceLocationInDatabase(deviceLocation = deviceLocation)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert device location", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = deviceLocation.uuid,
            entityType = EntityType.DEVICE_LOCATION,
            type = Job.Type.POST,
            payload = encode(value = deviceLocation)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncDeviceLocations() = withContext(context = Dispatcher.IO) {
        val job = Job(
            userUuid = account.userUuid,
            entityType = EntityType.DEVICE_LOCATION,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncDeviceLocation(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = uuid,
            entityType = EntityType.DEVICE_LOCATION,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun executeSyncDeviceLocations(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        var latestReceivedAt: Instant? = null
        val sync = AppFile.Sync.cache().value.orEmpty()
        val lastSyncKey = when {
            account.hasPermission(entityType = EntityType.DEVICE_LOCATION, permission = Permission.READ) -> AppFile.Sync.Key.DEVICE_LOCATIONS_LAST_SYNC_UTC
            else -> AppFile.Sync.Key.OWN_DEVICE_LOCATIONS_LAST_SYNC_UTC
        }
        val lastSync = sync[lastSyncKey]
        val receivedUuids = mutableSetOf<Uuid>()

        suspend fun fetchDeviceLocations(lastSync: String?): HttpResult<Unit> = httpClient.getPaginated<DeviceLocation>(
            request = HttpRequest(
                url = URL.DeviceLocations,
                headerMap = job.toHeaderMap(),
                queryMap = buildMap { if (!lastSync.isNullOrBlank()) put(key = Query.LastSyncUtc, value = lastSync) }
            ),
            pageSize = ServerConfigs.value.pageSize,
            cursorOf = { it.receivedAt.toString() to it.uuid.toString() }
        ) { deviceLocations ->
            latestReceivedAt = AppFile.Sync.latestReceivedAt(latest = latestReceivedAt, items = deviceLocations) { it.receivedAt }
            receivedUuids += deviceLocations.map { it.uuid }
            database.safeTransaction {
                syncDeviceLocationsInDatabase(deviceLocations = deviceLocations)
            }.fold(onSuccess = { HttpResult.Success(data = Unit) }, onFailure = { HttpResult.Error(error = it) })
        }

        val deltaResult = fetchDeviceLocations(lastSync = lastSync)
        val fullSync = (deltaResult as? HttpResult.Error)?.error is GoneException
        if (fullSync) Telemetry.info(tag = TAG, message = "Watermark older than the tombstone retention, running a full sync of device locations")
        val result = if (fullSync) fetchDeviceLocations(lastSync = null) else deltaResult

        when (result) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to sync device locations", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction { deleteStaleDeviceLocationsFromDatabase(receivedUuids = receivedUuids.takeIf { fullSync }) }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to delete stale device locations", throwable = it)
                    return@withContext it.toJobResult()
                }
                AppFile.Sync.saveWatermark(key = lastSyncKey, latestReceivedAt = latestReceivedAt)
                Telemetry.info(tag = TAG, message = "Successfully fetched device locations")
                JobResult.Success
            }
        }
    }

    override suspend fun executeSyncDeviceLocation(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        val entityUuid = job.entityUuid ?: return@withContext Throwable(message = "Missing entity uuid").toJobResult()

        when (val result = httpClient.get<DeviceLocation>(
            request = HttpRequest(
                url = URL.DeviceLocations,
                headerMap = job.toHeaderMap()
            ),
            uuid = entityUuid
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get remote device location $entityUuid", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction {
                    syncDeviceLocationInDatabase(deviceLocation = result.data)
                }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to sync device location $entityUuid", throwable = it)
                    return@withContext it.toJobResult()
                }
                Telemetry.info(tag = TAG, message = "Successfully fetched device location $entityUuid")
                JobResult.Success
            }
        }
    }

    override suspend fun executeUpsertDeviceLocation(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        val deviceLocation = job.payload?.let { decode<DeviceLocation>(value = it) } ?: run {
            val throwable = Throwable(message = "Unable to decode device location")
            Telemetry.error(tag = TAG, message = "Invalid device location payload", throwable = throwable)
            return@withContext throwable.toJobResult()
        }
        if (deviceLocation.userUuid != account.userUuid || deviceLocation.deletedAt != null) {
            account.validatePermission(tag = TAG, entityType = EntityType.DEVICE_LOCATION, permission = Permission.WRITE)?.let { return@withContext it.toJobResult() }
        }

        when (val result = httpClient.post<DeviceLocation, DeviceLocation>(
            request = HttpRequest(
                url = URL.DeviceLocations,
                headerMap = job.toHeaderMap(),
            ),
            body = deviceLocation
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to post device location", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction {
                    syncDeviceLocationInDatabase(deviceLocation = result.data)
                }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to sync device location", throwable = it)
                    return@withContext it.toJobResult()
                }
                Telemetry.info(tag = TAG, message = "Successfully upserted device location")
                JobResult.Success
            }
        }
    }

    /**
     * Synchronizes a single remote device location with the local database.
     * This function performs a conflict-aware update by fetching the local equivalent of the device location and comparing their `modifiedAt` timestamps.
     * The device location is only saved to the database if it does not exist locally, or if the remote version is not older than the local one.
     *
     * @param deviceLocation The remote [DeviceLocation] domain model to evaluate and potentially save.
     */
    private suspend fun syncDeviceLocationInDatabase(deviceLocation: DeviceLocation) {
        val localDeviceLocation = deviceLocationDao.getDeviceLocation(deviceLocationUuid = deviceLocation.uuid).awaitAsOneOrNull()
        if (localDeviceLocation == null || deviceLocation.modifiedAt >= localDeviceLocation.modifiedAt) upsertDeviceLocationInDatabase(deviceLocation = deviceLocation)
    }

    /**
     * Synchronizes a batch of remote device locations with the local database.
     * This function performs an optimized, conflict-aware synchronization.
     * It first queries the local database in chunks to find existing device locations.
     * It then compares the `modifiedAt` timestamps in memory, keeping any remote device location that is not older than its local counterpart.
     * Finally, it upserts the outdated device locations.
     *
     * @param deviceLocations The list of remote [DeviceLocation] objects to synchronize locally.
     */
    private suspend fun syncDeviceLocationsInDatabase(deviceLocations: List<DeviceLocation>) {
        val localDeviceLocationsMap = getDeviceLocationsByUuidsFromDatabase(uuids = deviceLocations.map { it.uuid }).associateBy { it.uuid }
        deviceLocations.forEach { deviceLocation ->
            val localDeviceLocation = localDeviceLocationsMap[deviceLocation.uuid]
            if (localDeviceLocation == null || deviceLocation.modifiedAt >= localDeviceLocation.modifiedAt) upsertDeviceLocationInDatabase(deviceLocation = deviceLocation)
        }
    }

    /**
     * Retrieves device locations matching the given UUIDs from the local database, in chunks.
     * SQLite limits the number of bound parameters allowed in a single statement, so large lists are split into batches before querying.
     *
     * @param uuids The device location UUIDs to look up.
     * @return The matching [DeviceLocationSchema] entities, merged across all chunks.
     */
    private suspend fun getDeviceLocationsByUuidsFromDatabase(uuids: List<Uuid>): List<DeviceLocationSchema> = buildList {
        uuids.chunked(size = ClientConfigs.value.batchSize).forEach { uuidChunk ->
            addAll(elements = deviceLocationDao.getDeviceLocationsByUuids(deviceLocationUuids = uuidChunk).awaitAsList())
        }
    }

    /**
     * Inserts or updates a device location in the local database.
     *
     * @param deviceLocation The [DeviceLocation] domain model containing the details to save.
     * @return `true` if the device location was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertDeviceLocationInDatabase(deviceLocation: DeviceLocation): Boolean =
        deviceLocationDao.upsertDeviceLocation(DeviceLocation = deviceLocation.toDeviceLocationSchema()) > 0

    /**
     * Deletes the local device locations deleted longer than [ServerConfigs.tombstoneRetention] ago and, after a full sync, the device locations in the scope the sync fetched it didn't receive.
     * The device locations with a pending or running job are kept.
     *
     * @param receivedUuids The uuids of the device locations a full sync received, or `null` after a delta sync.
     */
    private suspend fun deleteStaleDeviceLocationsFromDatabase(receivedUuids: Set<Uuid>?) {
        val before = now() - ServerConfigs.value.tombstoneRetention.milliseconds
        val purged = deviceLocationDao.getDeletedDeviceLocations().awaitAsList().filter { it.deletedAt < before }.map { it.uuid }
        val unreceived = receivedUuids?.let { received ->
            val local = when {
                account.hasPermission(entityType = EntityType.DEVICE_LOCATION, permission = Permission.READ) -> deviceLocationDao.getDeviceLocationUuids().awaitAsList()
                else -> deviceLocationDao.getDeviceLocationUuidsOfUser(userUuid = account.userUuid).awaitAsList()
            }
            local.filterNot { it in received }
        }.orEmpty()
        val active = scheduler.getActiveEntityUuids(entityType = EntityType.DEVICE_LOCATION)
        ((purged + unreceived).toSet() - active).chunked(size = ClientConfigs.value.batchSize).forEach { deviceLocationDao.deleteDeviceLocationsByUuids(deviceLocationUuids = it) }
    }

    companion object {
        private const val TAG = "DeviceLocationGateway"
    }
}
