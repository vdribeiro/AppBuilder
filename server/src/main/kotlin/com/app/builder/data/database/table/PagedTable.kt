package com.app.builder.data.database.table

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.selectAll
import com.app.builder.core.config.ServerConfigs

/**
 * Table of rows delivered to clients in pages, by the time the server stored them.
 *
 * @param name The table name.
 */
abstract class PagedTable(name: String): Table(name = name) {
    /** The timestamp at which the server last stored the row. */
    val receivedAt = timestamp(name = "received_at")

    /** The unique key of the row, ordering the rows stored at the same time. */
    abstract val key: Column<Uuid>
}

/**
 * Selects a page of rows stored since [lastSyncUtc], newest first, ordered by `receivedAt` then `key`. Must run inside a transaction.
 *
 * @receiver The table to select from.
 * @param lastSyncUtc The `receivedAt` from which rows are selected.
 * @param cursorUtc The `receivedAt` of the last row of the previous page, or `null` for the first page.
 * @param cursorUuid The `key` of the last row of the previous page, or `null` for the first page.
 * @param pageSize The maximum number of rows, coerced between 1 and [ServerConfigs] `maxPageSize`.
 * @param where An additional condition the rows must meet, or `null` for none.
 * @param columns The columns to select, or `null` for every column.
 * @return The selected rows.
 */
suspend fun PagedTable.getPage(
    lastSyncUtc: Instant,
    cursorUtc: Instant?,
    cursorUuid: Uuid?,
    pageSize: Int,
    where: Op<Boolean>? = null,
    columns: List<Column<*>>? = null
): List<ResultRow> = (if (columns == null) selectAll() else select(columns = columns))
    .where {
        val sinceLastSync = receivedAt greaterEq lastSyncUtc
        val page = when {
            cursorUtc == null || cursorUuid == null -> sinceLastSync
            else -> sinceLastSync and ((receivedAt less cursorUtc) or ((receivedAt eq cursorUtc) and (key less cursorUuid)))
        }
        if (where == null) page else page and where
    }
    .orderBy(receivedAt to SortOrder.DESC, key to SortOrder.DESC)
    .limit(count = pageSize.coerceIn(minimumValue = 1, maximumValue = ServerConfigs.value.maxPageSize))
    .toList()
