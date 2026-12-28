package com.app.builder.domain.usecase.material

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.MaterialTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.material.Material
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for materials use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class MaterialGateway(
    private val database: R2dbcDatabase
): MaterialUseCases {

    override suspend fun getMaterials(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Material>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            MaterialTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize)
                .map { it.toMaterial() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get materials since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getMaterial(uuid: Uuid): Outcome<Material> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            MaterialTable
                .getRow(uuid = uuid)
                ?.toMaterial()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get material $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertMaterial(material: Material): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            MaterialTable.upsertStamped(uuid = material.uuid, createdAt = material.createdAt, modifiedAt = material.modifiedAt, deletedAt = material.deletedAt) {
                it[MaterialTable.name] = material.name
                it[MaterialTable.description] = material.description
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert material ${material.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        return@withContext result
    }

    /**
     * Maps a database row to an [Material] domain model.
     *
     * @receiver A row from the [MaterialTable].
     * @return The mapped [Material].
     */
    private fun ResultRow.toMaterial(): Material = Material(
        uuid = this[MaterialTable.uuid],
        modifiedAt = this[MaterialTable.modifiedAt],
        createdAt = this[MaterialTable.createdAt],
        receivedAt = this[MaterialTable.receivedAt],
        deletedAt = this[MaterialTable.deletedAt],
        name = this[MaterialTable.name],
        description = this[MaterialTable.description]
    )

    companion object {
        private const val TAG = "MaterialGateway"
    }
}
