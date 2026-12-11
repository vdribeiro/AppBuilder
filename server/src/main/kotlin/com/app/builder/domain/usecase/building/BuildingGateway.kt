package com.app.builder.domain.usecase.building

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.BuildingTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.Building
import com.app.builder.domain.EntityType
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for buildings use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property notificationsUseCases Used to save a notification for the users that can read buildings whenever a building is upserted.
 */
class BuildingGateway(
    private val database: R2dbcDatabase,
    private val notificationsUseCases: NotificationsUseCases
): BuildingUseCases {

    override suspend fun getBuildings(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Building>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            BuildingTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize)
                .map { it.toBuilding() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get buildings since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getBuilding(uuid: Uuid): Outcome<Building> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            BuildingTable
                .getRow(uuid = uuid)
                ?.toBuilding()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get building $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertBuilding(building: Building): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            BuildingTable.upsertStamped(uuid = building.uuid, modifiedAt = building.modifiedAt, deletedAt = building.deletedAt) {
                it[BuildingTable.name] = building.name
                it[BuildingTable.description] = building.description
                it[BuildingTable.address] = building.address
                it[BuildingTable.latitude] = building.latitude
                it[BuildingTable.longitude] = building.longitude
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert building ${building.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        notificationsUseCases.saveNotification(
            title = "notification_building",
            description = "notification_building_updated",
            entityType = EntityType.BUILDING,
            entityUuid = building.uuid
        )

        return@withContext result
    }

    /**
     * Maps a database row to a [Building] domain model.
     *
     * @receiver A row from the [BuildingTable].
     * @return The mapped [Building].
     */
    private fun ResultRow.toBuilding(): Building = Building(
        uuid = this[BuildingTable.uuid],
        modifiedAt = this[BuildingTable.modifiedAt],
        receivedAt = this[BuildingTable.receivedAt],
        deletedAt = this[BuildingTable.deletedAt],
        name = this[BuildingTable.name],
        description = this[BuildingTable.description],
        address = this[BuildingTable.address],
        latitude = this[BuildingTable.latitude],
        longitude = this[BuildingTable.longitude]
    )

    companion object {
        private const val TAG = "BuildingGateway"
    }
}
