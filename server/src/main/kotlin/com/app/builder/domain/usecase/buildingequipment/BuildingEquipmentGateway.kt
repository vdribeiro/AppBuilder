package com.app.builder.domain.usecase.buildingequipment

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.BuildingEquipmentTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.BuildingEquipment
import com.app.builder.domain.EntityType
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for building equipments use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property notificationsUseCases Used to save a notification for the users that can read building equipments whenever a building equipment is upserted.
 */
class BuildingEquipmentGateway(
    private val database: R2dbcDatabase,
    private val notificationsUseCases: NotificationsUseCases
): BuildingEquipmentUseCases {

    override suspend fun getBuildingEquipments(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<BuildingEquipment>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            BuildingEquipmentTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize)
                .map { it.toBuildingEquipment() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get building equipments since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getBuildingEquipment(uuid: Uuid): Outcome<BuildingEquipment> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            BuildingEquipmentTable
                .getRow(uuid = uuid)
                ?.toBuildingEquipment()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get building equipment $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertBuildingEquipment(buildingEquipment: BuildingEquipment): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            BuildingEquipmentTable.upsertStamped(uuid = buildingEquipment.uuid, modifiedAt = buildingEquipment.modifiedAt, deletedAt = buildingEquipment.deletedAt) {
                it[BuildingEquipmentTable.buildingUuid] = buildingEquipment.buildingUuid
                it[BuildingEquipmentTable.equipmentUuid] = buildingEquipment.equipmentUuid
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert building equipment ${buildingEquipment.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        notificationsUseCases.saveNotification(
            title = "notification_building_equipment",
            description = "notification_building_equipment_updated",
            entityType = EntityType.BUILDING_EQUIPMENT,
            entityUuid = buildingEquipment.uuid
        )

        return@withContext result
    }

    /**
     * Maps a database row to a [BuildingEquipment] domain model.
     *
     * @receiver A row from the [BuildingEquipmentTable].
     * @return The mapped [BuildingEquipment].
     */
    private fun ResultRow.toBuildingEquipment(): BuildingEquipment = BuildingEquipment(
        modifiedAt = this[BuildingEquipmentTable.modifiedAt],
        receivedAt = this[BuildingEquipmentTable.receivedAt],
        deletedAt = this[BuildingEquipmentTable.deletedAt],
        buildingUuid = this[BuildingEquipmentTable.buildingUuid],
        equipmentUuid = this[BuildingEquipmentTable.equipmentUuid]
    )

    companion object {
        private const val TAG = "BuildingEquipmentGateway"
    }
}
