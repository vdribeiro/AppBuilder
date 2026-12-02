package com.app.builder.domain.usecase.devicelocation

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.upsert
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.security.uuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.core.locale.now
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.DeviceLocationTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.serializer.decode
import com.app.builder.domain.DeviceLocation
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.PushPayload
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for device location use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property notificationsUseCases Used to save a notification for the users that can read a device location whenever it is upserted.
 */
class DeviceLocationGateway(
    private val database: R2dbcDatabase,
    private val notificationsUseCases: NotificationsUseCases
): DeviceLocationUseCases {

    override suspend fun getDeviceLocations(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<DeviceLocation>> = withContext(context = Dispatcher.IO) {
        val effectivePageSize = pageSize.coerceIn(minimumValue = 1, maximumValue = ServerConfigs.value.maxPageSize)
        database.safeTransaction {
            DeviceLocationTable
                .selectAll()
                .where {
                    val sinceLastSync = DeviceLocationTable.receivedAt greaterEq lastSyncUtc
                    val page = when {
                        cursorUtc == null || cursorUuid == null -> sinceLastSync
                        else -> sinceLastSync and ((DeviceLocationTable.receivedAt less cursorUtc) or ((DeviceLocationTable.receivedAt eq cursorUtc) and (DeviceLocationTable.uuid less cursorUuid)))
                    }
                    if (userUuid == null) page else page and (DeviceLocationTable.userUuid eq userUuid)
                }
                .orderBy(DeviceLocationTable.receivedAt to SortOrder.DESC, DeviceLocationTable.uuid to SortOrder.DESC)
                .limit(count = effectivePageSize)
                .toList()
                .map { it.toDeviceLocation() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get device locations since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getDeviceLocation(uuid: Uuid): Outcome<DeviceLocation> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            DeviceLocationTable
                .selectAll()
                .where { DeviceLocationTable.uuid eq uuid }
                .firstOrNull()
                ?.toDeviceLocation()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get device location $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertDeviceLocation(deviceLocation: DeviceLocation): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            DeviceLocationTable.upsert {
                it[DeviceLocationTable.uuid] = deviceLocation.uuid
                it[DeviceLocationTable.modifiedAt] = deviceLocation.modifiedAt
                it[DeviceLocationTable.receivedAt] = now()
                it[DeviceLocationTable.deletedAt] = deviceLocation.deletedAt
                it[DeviceLocationTable.userUuid] = deviceLocation.userUuid
                it[DeviceLocationTable.provider] = deviceLocation.provider
                it[DeviceLocationTable.fixTime] = deviceLocation.fixTime
                it[DeviceLocationTable.deviceTime] = deviceLocation.deviceTime
                it[DeviceLocationTable.latitude] = deviceLocation.latitude
                it[DeviceLocationTable.longitude] = deviceLocation.longitude
                it[DeviceLocationTable.altitude] = deviceLocation.altitude
                it[DeviceLocationTable.accuracy] = deviceLocation.accuracy
                it[DeviceLocationTable.bearing] = deviceLocation.bearing
                it[DeviceLocationTable.speed] = deviceLocation.speed
            }.insertedCount > 0
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert device location ${deviceLocation.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        saveNotification(deviceLocation = deviceLocation)

        return@withContext result
    }

    /**
     * Persists a notification to the users with an active account that can read the device location: its user, and the users with a device location permission.
     * If the notification service is active, it will trigger a push notification to the users.
     *
     * @param deviceLocation The [deviceLocation] to use for the notification.
     */
    private suspend fun saveNotification(deviceLocation: DeviceLocation) {
        val users = database.safeTransaction {
            UserAccountTable
                .select(UserAccountTable.userUuid, UserAccountTable.permissions)
                .where { UserAccountTable.deletedAt.isNull() }
                .toList()
                .filter { it[UserAccountTable.userUuid] == deviceLocation.userUuid || decode<Map<EntityType, Permission>>(value = it[UserAccountTable.permissions])?.get(EntityType.DEVICE_LOCATION) != null }
                .map { it[UserAccountTable.userUuid] }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to get users of this device location", throwable = it)
        }.getOrDefault(defaultValue = emptyList())

        users.forEach { userUuid ->
            notificationsUseCases.saveNotification(
                PushPayload.EntityNotification(
                    uuid = uuid(),
                    userUuid = userUuid,
                    title = "device_location",
                    description = "device_location_updated",
                    entityType = EntityType.DEVICE_LOCATION,
                    entityUuid = deviceLocation.uuid,
                ),
            )
        }
    }

    /**
     * Maps a database row to a [DeviceLocation] domain model.
     *
     * @receiver A row from [DeviceLocationTable].
     * @return The mapped [DeviceLocation].
     */
    private fun ResultRow.toDeviceLocation(): DeviceLocation = DeviceLocation(
        uuid = this[DeviceLocationTable.uuid],
        modifiedAt = this[DeviceLocationTable.modifiedAt],
        receivedAt = this[DeviceLocationTable.receivedAt],
        deletedAt = this[DeviceLocationTable.deletedAt],
        userUuid = this[DeviceLocationTable.userUuid],
        provider = this[DeviceLocationTable.provider],
        fixTime = this[DeviceLocationTable.fixTime],
        deviceTime = this[DeviceLocationTable.deviceTime],
        latitude = this[DeviceLocationTable.latitude],
        longitude = this[DeviceLocationTable.longitude],
        altitude = this[DeviceLocationTable.altitude],
        accuracy = this[DeviceLocationTable.accuracy],
        bearing = this[DeviceLocationTable.bearing],
        speed = this[DeviceLocationTable.speed],
    )

    companion object {
        private const val TAG = "DeviceLocationGateway"
    }
}
