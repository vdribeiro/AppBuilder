package com.app.builder.data.database.table

/** Table for storing tasks. */
object TaskTable: SyncedTable(name = "task") {
    /** The title of the task. */
    val title = text(name = "title")
    /** The descriptive content detailing the task. */
    val description = text(name = "description")
    /** The state of the task. */
    val state = text(name = "state")
}
