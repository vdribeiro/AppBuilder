package com.app.builder.domain.gateway.devicelocation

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
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.DeviceLocationSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.deleteStaleRows
import com.app.builder.domain.scheduler.mergePage
import com.app.builder.domain.scheduler.postItem
import com.app.builder.domain.scheduler.queueGet
import com.app.builder.domain.scheduler.syncCollection
import com.app.builder.domain.scheduler.syncItem
import database.AppDatabase

/**
 * Gateway implementation for DeviceLocation Use Cases and Repository.
 * An account reads the device locations of every user with the [Permission.READ] permission and its own without it.
 * It writes any device location with the [Permission.WRITE] permission and only creates its own without it.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for device location data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class DeviceLocationGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): DeviceLocationUseCases, DeviceLocationRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the device locations table. */
    private val deviceLocationDao = database.deviceLocationQueries

    /** Whether the account can read the device locations of every user, rather than only its own. */
    private val canReadDeviceLocations get() = account.hasPermission(permissionType = PermissionType.DEVICE_LOCATION, permission = Permission.READ)

    override fun observeDeviceLocations(): Flow<List<DeviceLocation>> = currentAccount.flatMapPermissions {
        val query = when {
            canReadDeviceLocations -> deviceLocationDao.getDeviceLocations(mapper = ::DeviceLocationSchema)
            else -> deviceLocationDao.getDeviceLocationsOfUser(userUuid = account.userUuid, mapper = ::DeviceLocationSchema)
        }

        return@flatMapPermissions query
            .asFlow { it.toDeviceLocation() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.DEVICE_LOCATION) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe device locations", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeDeviceLocation(uuid: Uuid): Flow<DeviceLocation?> = currentAccount.flatMapPermissions {
        deviceLocationDao.getDeviceLocation(deviceLocationUuid = uuid)
            .asFlow { it.toDeviceLocation() }
            .map { deviceLocations -> deviceLocations.firstOrNull()?.takeIf { canReadDeviceLocations || it.userUuid == account.userUuid } }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe device location", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun upsertDeviceLocation(deviceLocation: DeviceLocation) = withContext(context = Dispatcher.IO) {
        val created = deviceLocation.userUuid == account.userUuid && deviceLocation.deletedAt == null && deviceLocationDao.getDeviceLocation(deviceLocationUuid = deviceLocation.uuid).awaitAsOneOrNull() == null
        if (!created) account.validatePermission(tag = TAG, permissionType = PermissionType.DEVICE_LOCATION, permission = Permission.WRITE)?.let { return@withContext }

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
        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.DEVICE_LOCATION)
    }

    override suspend fun syncDeviceLocation(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.DEVICE_LOCATION, entityUuid = uuid)
    }

    override suspend fun executeSyncDeviceLocations(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.syncCollection<DeviceLocation>(
            tag = TAG,
            name = "device locations",
            job = job,
            database = database,
            url = URL.DeviceLocations,
            lastSyncKey = if (canReadDeviceLocations) SyncFile.Key.DEVICE_LOCATIONS_LAST_SYNC_UTC else SyncFile.Key.OWN_DEVICE_LOCATIONS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeUnless { canReadDeviceLocations },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncDeviceLocationsInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.DEVICE_LOCATION,
                    receivedUuids = receivedUuids,
                    getDeleted = { deviceLocationDao.getDeletedDeviceLocations().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = {
                        when {
                            canReadDeviceLocations -> deviceLocationDao.getDeviceLocationUuids().awaitAsList()
                            else -> deviceLocationDao.getDeviceLocationUuidsOfUser(userUuid = account.userUuid).awaitAsList()
                        }
                    },
                    delete = { deviceLocationDao.deleteDeviceLocationsByUuids(deviceLocationUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncDeviceLocation(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.syncItem<DeviceLocation>(
            tag = TAG,
            name = "device location",
            job = job,
            database = database,
            url = URL.DeviceLocations,
            save = { syncDeviceLocationsInDatabase(deviceLocations = listOf(it)) }
        )
    }

    override suspend fun executeUpsertDeviceLocation(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.postItem<DeviceLocation>(
            tag = TAG,
            name = "device location",
            job = job,
            database = database,
            url = URL.DeviceLocations,
            validate = { if (it.userUuid != account.userUuid || it.deletedAt != null) account.validatePermission(tag = TAG, permissionType = PermissionType.DEVICE_LOCATION, permission = Permission.WRITE) else null },
            save = { syncDeviceLocationsInDatabase(deviceLocations = listOf(it)) }
        )
    }

    /**
     * Saves the device locations that have no local row, or that are not older than it.
     *
     * @param deviceLocations The device locations to save.
     */
    private suspend fun syncDeviceLocationsInDatabase(deviceLocations: List<DeviceLocation>) = mergePage(
        items = deviceLocations,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> deviceLocationDao.getDeviceLocationsByUuids(deviceLocationUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertDeviceLocationInDatabase(deviceLocation = it) }
    )

    /**
     * Inserts or updates a device location in the local database.
     *
     * @param deviceLocation The [DeviceLocation] domain model containing the details to save.
     * @return `true` if the device location was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertDeviceLocationInDatabase(deviceLocation: DeviceLocation): Boolean =
        deviceLocationDao.upsertDeviceLocation(DeviceLocation = deviceLocation.toDeviceLocationSchema()) > 0

    companion object {
        private const val TAG = "DeviceLocationGateway"
    }
}
