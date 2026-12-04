package com.app.builder.data.database.table

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.statements.UpsertStatement
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.upsert
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now

/**
 * Table of rows synced to clients by the time the server stored them, and soft deleted as tombstones.
 *
 * @param name The table name.
 */
abstract class SyncedTable(name: String): Table(name = name) {
    /** The unique, immutable identifier for the row. */
    val uuid = uuid(name = "uuid")
    /** The timestamp indicating when this row was last updated. */
    val modifiedAt = timestamp(name = "modified_at")
    /** The timestamp at which the server last stored the row. */
    val receivedAt = timestamp(name = "received_at")
    /** The timestamp indicating when this row was deleted. */
    val deletedAt = timestamp(name = "deleted_at").nullable()

    override val primaryKey = PrimaryKey(firstColumn = uuid)

    init {
        index(isUnique = false, receivedAt, uuid)
    }
}

/**
 * Selects a page of rows stored since [lastSyncUtc], newest first, ordered by `receivedAt` then `uuid`. Must run inside a transaction.
 *
 * @receiver The table to select from.
 * @param lastSyncUtc The `receivedAt` from which rows are selected.
 * @param cursorUtc The `receivedAt` of the last row of the previous page, or `null` for the first page.
 * @param cursorUuid The `uuid` of the last row of the previous page, or `null` for the first page.
 * @param pageSize The maximum number of rows, coerced between 1 and [ServerConfigs] `maxPageSize`.
 * @param where An additional condition the rows must meet, or `null` for none.
 * @return The selected rows.
 */
suspend fun SyncedTable.getPage(
    lastSyncUtc: Instant,
    cursorUtc: Instant?,
    cursorUuid: Uuid?,
    pageSize: Int,
    where: Op<Boolean>? = null
): List<ResultRow> = selectAll()
    .where {
        val sinceLastSync = receivedAt greaterEq lastSyncUtc
        val page = when {
            cursorUtc == null || cursorUuid == null -> sinceLastSync
            else -> sinceLastSync and ((receivedAt less cursorUtc) or ((receivedAt eq cursorUtc) and (uuid less cursorUuid)))
        }
        if (where == null) page else page and where
    }
    .orderBy(receivedAt to SortOrder.DESC, uuid to SortOrder.DESC)
    .limit(count = pageSize.coerceIn(minimumValue = 1, maximumValue = ServerConfigs.value.maxPageSize))
    .toList()

/**
 * Selects the row with the given [uuid]. Must run inside a transaction.
 *
 * @receiver The table to select from.
 * @param uuid The uuid of the row.
 * @return The row, or `null` if none has the [uuid].
 */
suspend fun SyncedTable.getRow(uuid: Uuid): ResultRow? = selectAll()
    .where { this@getRow.uuid eq uuid }
    .firstOrNull()

/**
 * Inserts or updates a row, setting its synced columns and stamping `receivedAt` with the current time. Must run inside a transaction.
 *
 * @receiver The table to write to.
 * @param uuid The uuid of the row.
 * @param modifiedAt The time the row was last updated.
 * @param deletedAt The time the row was deleted, or `null`.
 * @param body Sets the remaining columns.
 * @return `true` if a row was inserted or updated.
 */
suspend fun <T: SyncedTable> T.upsertStamped(
    uuid: Uuid,
    modifiedAt: Instant,
    deletedAt: Instant?,
    body: T.(UpsertStatement<Long>) -> Unit
): Boolean = upsert {
    it[this.uuid] = uuid
    it[this.modifiedAt] = modifiedAt
    it[this.receivedAt] = now()
    it[this.deletedAt] = deletedAt
    body(it)
}.insertedCount > 0

/**
 * Deletes the rows whose `deletedAt` is set and whose `receivedAt` is before [before]. Must run inside a transaction.
 *
 * @receiver The table to purge.
 * @param before The `receivedAt` before which deleted rows are purged.
 * @return The number of deleted rows.
 */
suspend fun SyncedTable.purge(before: Instant): Int = deleteWhere { deletedAt.isNotNull() and (receivedAt less before) }
