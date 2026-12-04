package com.app.builder.domain.usecase.buildingmaterial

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
import com.app.builder.data.database.table.BuildingMaterialTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.data.serializer.decode
import com.app.builder.domain.BuildingMaterial
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.PushPayload
import com.app.builder.domain.grants
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for building materials use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property notificationsUseCases Used to save a notification for the users that can read building materials whenever a building material is upserted.
 */
class BuildingMaterialGateway(
    private val database: R2dbcDatabase,
    private val notificationsUseCases: NotificationsUseCases
): BuildingMaterialUseCases {

    override suspend fun getBuildingMaterials(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<BuildingMaterial>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            BuildingMaterialTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize)
                .map { it.toBuildingMaterial() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get building materials since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getBuildingMaterial(uuid: Uuid): Outcome<BuildingMaterial> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            BuildingMaterialTable
                .getRow(uuid = uuid)
                ?.toBuildingMaterial()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get building material $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertBuildingMaterial(buildingMaterial: BuildingMaterial): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            BuildingMaterialTable.upsertStamped(uuid = buildingMaterial.uuid, modifiedAt = buildingMaterial.modifiedAt, deletedAt = buildingMaterial.deletedAt) {
                it[BuildingMaterialTable.buildingUuid] = buildingMaterial.buildingUuid
                it[BuildingMaterialTable.materialUuid] = buildingMaterial.materialUuid
                it[BuildingMaterialTable.quantity] = buildingMaterial.quantity
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert building material ${buildingMaterial.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        saveNotification(buildingMaterial = buildingMaterial)

        return@withContext result
    }

    /**
     * Persists a notification to the users with an active account that can read building materials.
     * If the notification service is active, it will trigger a push notification to the users.
     *
     * @param buildingMaterial The [BuildingMaterial] to use for the notification.
     */
    private suspend fun saveNotification(buildingMaterial: BuildingMaterial) {
        val users = database.safeTransaction {
            UserAccountTable
                .select(UserAccountTable.userUuid, UserAccountTable.permissions)
                .where { UserAccountTable.deletedAt.isNull() }
                .toList()
                .filter { decode<Map<EntityType, Permission>>(value = it[UserAccountTable.permissions])?.grants(entityType = EntityType.BUILDING_MATERIAL, permission = Permission.READ) == true }
                .map { it[UserAccountTable.userUuid] }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to get users of this building material", throwable = it)
        }.getOrDefault(defaultValue = emptyList())

        users.forEach { userUuid ->
            notificationsUseCases.saveNotification(
                PushPayload.EntityNotification(
                    uuid = uuid(),
                    userUuid = userUuid,
                    title = "building_material",
                    description = "building_material_updated",
                    entityType = EntityType.BUILDING_MATERIAL,
                    entityUuid = buildingMaterial.uuid,
                ),
            )
        }
    }

    /**
     * Maps a database row to a [BuildingMaterial] domain model.
     *
     * @receiver A row from the [BuildingMaterialTable].
     * @return The mapped [BuildingMaterial].
     */
    private fun ResultRow.toBuildingMaterial(): BuildingMaterial = BuildingMaterial(
        modifiedAt = this[BuildingMaterialTable.modifiedAt],
        receivedAt = this[BuildingMaterialTable.receivedAt],
        deletedAt = this[BuildingMaterialTable.deletedAt],
        buildingUuid = this[BuildingMaterialTable.buildingUuid],
        materialUuid = this[BuildingMaterialTable.materialUuid],
        quantity = this[BuildingMaterialTable.quantity]
    )

    companion object {
        private const val TAG = "BuildingMaterialGateway"
    }
}
