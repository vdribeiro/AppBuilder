package com.app.builder.domain.usecase.equipment

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.kotlin.toEnumOrNull
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.query.equipmentsOf
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.EquipmentTable
import com.app.builder.data.database.table.EquipmentUserTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for equipments use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class EquipmentGateway(
    private val database: R2dbcDatabase
): EquipmentUseCases {

    override suspend fun getEquipments(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Equipment>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            EquipmentTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize, where = userUuid?.let { EquipmentTable.uuid inSubQuery EquipmentUserTable.equipmentsOf(userUuid = it) })
                .mapNotNull { it.toEquipment() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get equipments since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getEquipment(uuid: Uuid): Outcome<Equipment> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            EquipmentTable
                .getRow(uuid = uuid)
                ?.toEquipment()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get equipment $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun isEquipmentOfUser(uuid: Uuid, userUuid: Uuid): Outcome<Boolean> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            val link = EquipmentUser(equipmentUuid = uuid, userUuid = userUuid)
            Outcome.Success(data = EquipmentUserTable.getRow(uuid = link.uuid)?.let { it[EquipmentUserTable.deletedAt] == null } == true)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to check if equipment $uuid is linked to user $userUuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertEquipment(equipment: Equipment, linkedUserUuid: Uuid?): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            if (linkedUserUuid != null) {
                val link = EquipmentUser(equipmentUuid = equipment.uuid, userUuid = linkedUserUuid)
                EquipmentUserTable.upsertStamped(uuid = link.uuid, createdAt = link.createdAt, modifiedAt = link.modifiedAt, deletedAt = link.deletedAt) {
                    it[EquipmentUserTable.equipmentUuid] = link.equipmentUuid
                    it[EquipmentUserTable.userUuid] = link.userUuid
                }
            }
            EquipmentTable.upsertStamped(uuid = equipment.uuid, createdAt = equipment.createdAt, modifiedAt = equipment.modifiedAt, deletedAt = equipment.deletedAt) {
                it[EquipmentTable.name] = equipment.name
                it[EquipmentTable.description] = equipment.description
                it[EquipmentTable.status] = equipment.status.name
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert equipment ${equipment.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        return@withContext result
    }

    /**
     * Maps a database row to an [Equipment] domain model.
     *
     * @receiver A row from the [EquipmentTable].
     * @return The mapped [Equipment], or `null` if the stored status is unrecognized.
     */
    private fun ResultRow.toEquipment(): Equipment? = Equipment(
        uuid = this[EquipmentTable.uuid],
        modifiedAt = this[EquipmentTable.modifiedAt],
        createdAt = this[EquipmentTable.createdAt],
        receivedAt = this[EquipmentTable.receivedAt],
        deletedAt = this[EquipmentTable.deletedAt],
        name = this[EquipmentTable.name],
        description = this[EquipmentTable.description],
        status = this[EquipmentTable.status].toEnumOrNull() ?: run {
            Telemetry.error(tag = TAG, message = "Invalid equipment status: ${this[EquipmentTable.status]}")
            return null
        }
    )

    companion object {
        private const val TAG = "EquipmentGateway"
    }
}
