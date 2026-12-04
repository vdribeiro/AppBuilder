package com.app.builder.domain.usecase.equipment

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.select
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.security.uuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.EquipmentTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.data.serializer.decode
import com.app.builder.domain.EntityType
import com.app.builder.domain.Equipment
import com.app.builder.domain.Permission
import com.app.builder.domain.PushPayload
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.toOutcome
import com.app.builder.toEnumOrNull

/**
 * Gateway implementation for equipments use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property notificationsUseCases Used to save a notification for the users that can read equipments whenever an equipment is upserted.
 */
class EquipmentGateway(
    private val database: R2dbcDatabase,
    private val notificationsUseCases: NotificationsUseCases
): EquipmentUseCases {

    override suspend fun getEquipments(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Equipment>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            EquipmentTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize)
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

    override suspend fun upsertEquipment(equipment: Equipment): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            EquipmentTable.upsertStamped(uuid = equipment.uuid, modifiedAt = equipment.modifiedAt, deletedAt = equipment.deletedAt) {
                it[EquipmentTable.name] = equipment.name
                it[EquipmentTable.description] = equipment.description
                it[EquipmentTable.status] = equipment.status.name
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert equipment ${equipment.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        saveNotification(equipment = equipment)

        return@withContext result
    }

    /**
     * Persists a notification to the users with an active account that can read equipments.
     * If the notification service is active, it will trigger a push notification to the users.
     *
     * @param equipment The [equipment] to use for the notification.
     */
    private suspend fun saveNotification(equipment: Equipment) {
        val users = database.safeTransaction {
            UserAccountTable
                .select(UserAccountTable.userUuid, UserAccountTable.permissions)
                .where { UserAccountTable.deletedAt.isNull() }
                .toList()
                .filter { decode<Map<EntityType, Permission>>(value = it[UserAccountTable.permissions])?.get(EntityType.EQUIPMENT) != null }
                .map { it[UserAccountTable.userUuid] }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to get users of this equipment", throwable = it)
        }.getOrDefault(defaultValue = emptyList())

        users.forEach { userUuid ->
            notificationsUseCases.saveNotification(
                PushPayload.EntityNotification(
                    uuid = uuid(),
                    userUuid = userUuid,
                    title = "equipment",
                    description = "equipment_updated",
                    entityType = EntityType.EQUIPMENT,
                    entityUuid = equipment.uuid,
                ),
            )
        }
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
