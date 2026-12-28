package com.app.builder.domain.usecase.buildinguser

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.query.buildingsOf
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.BuildingEquipmentTable
import com.app.builder.data.database.table.BuildingMaterialTable
import com.app.builder.data.database.table.BuildingTable
import com.app.builder.data.database.table.BuildingUserTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.restamp
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for building users use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class BuildingUserGateway(
    private val database: R2dbcDatabase
): BuildingUserUseCases {

    override suspend fun getBuildingUsers(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<BuildingUser>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            BuildingUserTable
                .getPage(
                    lastSyncUtc = lastSyncUtc,
                    cursorUtc = cursorUtc,
                    cursorUuid = cursorUuid,
                    pageSize = pageSize,
                    where = userUuid?.let { (BuildingUserTable.buildingUuid inSubQuery BuildingUserTable.buildingsOf(userUuid = it)) or (BuildingUserTable.userUuid eq it) })
                .map { it.toBuildingUser() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get building users since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getBuildingUser(uuid: Uuid): Outcome<BuildingUser> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            BuildingUserTable
                .getRow(uuid = uuid)
                ?.toBuildingUser()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get building user $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertBuildingUser(buildingUser: BuildingUser): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            BuildingUserTable.upsertStamped(uuid = buildingUser.uuid, createdAt = buildingUser.createdAt, modifiedAt = buildingUser.modifiedAt, deletedAt = buildingUser.deletedAt) {
                it[BuildingUserTable.buildingUuid] = buildingUser.buildingUuid
                it[BuildingUserTable.userUuid] = buildingUser.userUuid
            }.also {
                // A user linked to a building that reads only its own buildings has never received the building or its links, which are delivered by their receipt time
                if (buildingUser.deletedAt == null) {
                    BuildingTable.restamp { BuildingTable.uuid eq buildingUser.buildingUuid }
                    BuildingUserTable.restamp { BuildingUserTable.buildingUuid eq buildingUser.buildingUuid }
                    BuildingEquipmentTable.restamp { BuildingEquipmentTable.buildingUuid eq buildingUser.buildingUuid }
                    BuildingMaterialTable.restamp { BuildingMaterialTable.buildingUuid eq buildingUser.buildingUuid }
                }
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert building user ${buildingUser.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        return@withContext result
    }

    /**
     * Maps a database row to a [BuildingUser] domain model.
     *
     * @receiver A row from the [BuildingUserTable].
     * @return The mapped [BuildingUser].
     */
    private fun ResultRow.toBuildingUser(): BuildingUser = BuildingUser(
        modifiedAt = this[BuildingUserTable.modifiedAt],
        createdAt = this[BuildingUserTable.createdAt],
        receivedAt = this[BuildingUserTable.receivedAt],
        deletedAt = this[BuildingUserTable.deletedAt],
        buildingUuid = this[BuildingUserTable.buildingUuid],
        userUuid = this[BuildingUserTable.userUuid]
    )

    companion object {
        private const val TAG = "BuildingUserGateway"
    }
}
