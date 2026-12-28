package com.app.builder.domain.usecase.building

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.query.buildingsOf
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.BuildingTable
import com.app.builder.data.database.table.BuildingUserTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for buildings use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class BuildingGateway(
    private val database: R2dbcDatabase
): BuildingUseCases {

    override suspend fun getBuildings(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Building>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            BuildingTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize, where = userUuid?.let { BuildingTable.uuid inSubQuery BuildingUserTable.buildingsOf(userUuid = it) })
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

    override suspend fun isBuildingOfUser(uuid: Uuid, userUuid: Uuid): Outcome<Boolean> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            val link = BuildingUser(buildingUuid = uuid, userUuid = userUuid)
            Outcome.Success(data = BuildingUserTable.getRow(uuid = link.uuid)?.let { it[BuildingUserTable.deletedAt] == null } == true)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to check if building $uuid is linked to user $userUuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertBuilding(building: Building, linkedUserUuid: Uuid?): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            if (linkedUserUuid != null) {
                val link = BuildingUser(buildingUuid = building.uuid, userUuid = linkedUserUuid)
                BuildingUserTable.upsertStamped(uuid = link.uuid, createdAt = link.createdAt, modifiedAt = link.modifiedAt, deletedAt = link.deletedAt) {
                    it[BuildingUserTable.buildingUuid] = link.buildingUuid
                    it[BuildingUserTable.userUuid] = link.userUuid
                }
            }
            BuildingTable.upsertStamped(uuid = building.uuid, createdAt = building.createdAt, modifiedAt = building.modifiedAt, deletedAt = building.deletedAt) {
                it[BuildingTable.name] = building.name
                it[BuildingTable.description] = building.description
                it[BuildingTable.address] = building.address
                it[BuildingTable.latitude] = building.latitude
                it[BuildingTable.longitude] = building.longitude
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert building ${building.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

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
        createdAt = this[BuildingTable.createdAt],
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
