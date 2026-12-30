package com.app.builder.data.database.table

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.statements.UpsertStatement
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.update
import org.jetbrains.exposed.v1.r2dbc.upsert
import com.app.builder.core.locale.now

/**
 * Table of rows edited on clients, synced to them by the time the server stored them, and soft deleted as tombstones.
 *
 * @param name The table name.
 */
abstract class SyncedTable(name: String): PagedTable(name = name) {
    /** The unique, immutable identifier for the row. */
    val uuid = uuid(name = "uuid")
    /** The timestamp indicating when this row was created, set by the client that created it. */
    val createdAt = timestamp(name = "created_at")
    /** The timestamp indicating when this row was last updated. */
    val modifiedAt = timestamp(name = "modified_at")
    /** The timestamp indicating when this row was deleted. */
    val deletedAt = timestamp(name = "deleted_at").nullable()

    override val key: Column<Uuid> get() = uuid

    override val primaryKey = PrimaryKey(firstColumn = uuid)

    init {
        index(isUnique = false, receivedAt, uuid)
    }
}

/**
 * Selects the row with the given [uuid]. Must run inside a transaction.
 *
 * @receiver The table to select from.
 * @param uuid The UUID of the row.
 * @return The row, or `null` if none has the [uuid].
 */
suspend fun SyncedTable.getRow(uuid: Uuid): ResultRow? = selectAll()
    .where { this@getRow.uuid eq uuid }
    .firstOrNull()

/**
 * Inserts or updates a row, setting its synced columns and stamping `receivedAt` with the current time. Must run inside a transaction.
 *
 * @receiver The table to write to.
 * @param uuid The UUID of the row.
 * @param createdAt The time the row was created.
 * @param modifiedAt The time the row was last updated.
 * @param deletedAt The time the row was deleted, or `null`.
 * @param onUpdateExclude The columns that keep their stored value when the row is updated. `createdAt` by default.
 * @param body Sets the remaining columns.
 * @return `true` if a row was inserted or updated.
 */
suspend fun <T: SyncedTable> T.upsertStamped(
    uuid: Uuid,
    createdAt: Instant,
    modifiedAt: Instant,
    deletedAt: Instant?,
    onUpdateExclude: List<Column<*>> = listOf(this.createdAt),
    body: T.(UpsertStatement<Long>) -> Unit
): Boolean = upsert(onUpdateExclude = onUpdateExclude) {
    it[this.uuid] = uuid
    it[this.createdAt] = createdAt
    it[this.modifiedAt] = modifiedAt
    it[this.receivedAt] = now()
    it[this.deletedAt] = deletedAt
    body(it)
}.insertedCount > 0

/**
 * Sets `receivedAt` to the current time on the rows that are not deleted and meet a condition. The clients receive those rows again on their next delta sync. Must run inside a transaction.
 *
 * @receiver The table to update.
 * @param where The condition the rows must meet.
 * @return The number of rows updated.
 */
suspend fun <T: SyncedTable> T.restamp(where: T.() -> Op<Boolean>): Int = update(where = { deletedAt.isNull() and where() }) {
    it[receivedAt] = now()
}

/**
 * The condition met by the rows a purge deletes: their `deletedAt` is set and their `receivedAt` is before [before].
 *
 * @receiver The table to purge.
 * @param before The `receivedAt` before which deleted rows are purged.
 * @return The condition.
 */
fun SyncedTable.isPurgeable(before: Instant): Op<Boolean> = deletedAt.isNotNull() and (receivedAt less before)

/**
 * Selects the UUIDs of the rows that meet [isPurgeable]. Must run inside a transaction.
 *
 * @receiver The table to select from.
 * @param before The `receivedAt` before which deleted rows are purged.
 * @return The UUIDs of the rows.
 */
suspend fun SyncedTable.getPurgeableUuids(before: Instant): List<Uuid> = select(uuid)
    .where { isPurgeable(before = before) }
    .map { it[uuid] }
    .toList()

/**
 * Deletes the rows that meet [isPurgeable]. Must run inside a transaction.
 *
 * @receiver The table to purge.
 * @param before The `receivedAt` before which deleted rows are purged.
 * @return The number of deleted rows.
 */
suspend fun SyncedTable.purge(before: Instant): Int = deleteWhere { isPurgeable(before = before) }
