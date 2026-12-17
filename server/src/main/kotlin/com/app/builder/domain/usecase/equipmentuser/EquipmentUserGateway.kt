package com.app.builder.domain.usecase.equipmentuser

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.EquipmentUserTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for equipment users use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class EquipmentUserGateway(
    private val database: R2dbcDatabase
): EquipmentUserUseCases {

    override suspend fun getEquipmentUsers(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<EquipmentUser>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            EquipmentUserTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize)
                .map { it.toEquipmentUser() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get equipment users since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getEquipmentUser(uuid: Uuid): Outcome<EquipmentUser> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            EquipmentUserTable
                .getRow(uuid = uuid)
                ?.toEquipmentUser()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get equipment user $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertEquipmentUser(equipmentUser: EquipmentUser): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            EquipmentUserTable.upsertStamped(uuid = equipmentUser.uuid, modifiedAt = equipmentUser.modifiedAt, deletedAt = equipmentUser.deletedAt) {
                it[EquipmentUserTable.equipmentUuid] = equipmentUser.equipmentUuid
                it[EquipmentUserTable.userUuid] = equipmentUser.userUuid
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert equipment user ${equipmentUser.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        return@withContext result
    }

    /**
     * Maps a database row to a [EquipmentUser] domain model.
     *
     * @receiver A row from the [EquipmentUserTable].
     * @return The mapped [EquipmentUser].
     */
    private fun ResultRow.toEquipmentUser(): EquipmentUser = EquipmentUser(
        modifiedAt = this[EquipmentUserTable.modifiedAt],
        receivedAt = this[EquipmentUserTable.receivedAt],
        deletedAt = this[EquipmentUserTable.deletedAt],
        equipmentUuid = this[EquipmentUserTable.equipmentUuid],
        userUuid = this[EquipmentUserTable.userUuid]
    )

    companion object {
        private const val TAG = "EquipmentUserGateway"
    }
}
